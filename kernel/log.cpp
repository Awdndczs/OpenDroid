// SPDX-License-Identifier: GPL-3.0-or-later

#include "log.h"

#include <sys/stat.h>
#include <time.h>

#include <atomic>
#include <cstring>

#include <cstdio>
#include <cstdlib>
#include <fcntl.h>
#include <unistd.h>

namespace idroid {

// Silent by default (pass --log missing,trap,... to enable): unbuffered kMissing writes
// otherwise emit hundreds of thousands of lines per boot. Fatal/crash/dump logf() lines
// are unconditional.
uint32_t g_log_mask = 0;
char g_log_only[256];
namespace {
uint32_t g_full = 0;
}
uint32_t g_log_full_mask() { return g_full; }

void log_program(const char* base) {
  if (!g_log_only[0]) return;
  if (!g_full) g_full = g_log_mask;
  constexpr uint32_t kDetail = static_cast<uint32_t>(Log::kTrap) | static_cast<uint32_t>(Log::kEnter) |
                               static_cast<uint32_t>(Log::kVm) | static_cast<uint32_t>(Log::kPath) |
                               static_cast<uint32_t>(Log::kCaller);
  bool match = false;
  size_t n = strlen(base);
  for (const char* p = g_log_only; *p;) {
    const char* e = strchr(p, ',');
    size_t len = e ? static_cast<size_t>(e - p) : strlen(p);
    if (len == n && strncmp(p, base, n) == 0) match = true;
    p += len + (e ? 1 : 0);
  }
  g_log_mask = match ? g_full : (g_full & ~kDetail);
}

void log_init() {
  // Its own open file description in append mode when stderr is a file: guests share
  // stdout/stderr's offset and may seek it (or write over the kernel's lines).
  char link[64], path[512];
  snprintf(link, sizeof link, "/proc/self/fd/2");
  ssize_t n = readlink(link, path, sizeof path - 1);
  struct stat st;
  if (n > 0 && fstat(2, &st) == 0 && S_ISREG(st.st_mode)) {
    path[n] = 0;
    int fd = open(path, O_WRONLY | O_APPEND | O_CLOEXEC);
    if (fd >= 0) {
      dup3(fd, kLogFd, O_CLOEXEC);
      close(fd);
      return;
    }
  }
  dup3(2, kLogFd, O_CLOEXEC);
}

bool is_log_file(int fd, const char* path) {
  struct stat a, b;
  if (fstat(kLogFd, &a) != 0 || !S_ISREG(a.st_mode)) return false;
  int r = path ? stat(path, &b) : fstat(fd, &b);
  return r == 0 && a.st_dev == b.st_dev && a.st_ino == b.st_ino;
}

void vlogf(const char* fmt, va_list ap) {
  char buf[4608];
  int n = vsnprintf(buf, sizeof buf - 1, fmt, ap);
  if (n < 0) return;
  if (n > static_cast<int>(sizeof buf) - 2) n = sizeof buf - 2;
  if (n == 0 || buf[n - 1] != '\n') buf[n++] = '\n';
  ssize_t ignored = write(kLogFd, buf, n);
  (void)ignored;
}

void logf(const char* fmt, ...) {
  va_list ap;
  va_start(ap, fmt);
  vlogf(fmt, ap);
  va_end(ap);
}

void fatal(const char* fmt, ...) {
  va_list ap;
  va_start(ap, fmt);
  logf("ikernel: fatal:");
  vlogf(fmt, ap);
  va_end(ap);
  _exit(134);
}

}  // namespace idroid

namespace idroid {

int64_t mono_ns() {
  timespec t{};
  clock_gettime(CLOCK_MONOTONIC, &t);
  return static_cast<int64_t>(t.tv_sec) * 1000000000LL + t.tv_nsec;
}

namespace {
// A slot a trap: the thread, the call's name and its first two words, and when. Written
// under a per-slot sequence number, so a dump never prints half of one call and half of the
// one that took its place.
struct TraceSlot {
  std::atomic<uint64_t> seq{0};
  int tid = 0;
  const char* name = nullptr;
  uint64_t a0 = 0, a1 = 0;
  int64_t ns = 0;
};
constexpr uint32_t kTraceSlots = 2048;
TraceSlot g_trace[kTraceSlots];
std::atomic<uint32_t> g_trace_next{0};
}  // namespace

void trace_enter(int host_tid, const char* name, uint64_t a0, uint64_t a1) {
  const uint32_t i = g_trace_next.fetch_add(1, std::memory_order_relaxed) % kTraceSlots;
  TraceSlot& t = g_trace[i];
  const uint64_t s = t.seq.load(std::memory_order_relaxed);
  t.seq.store(s + 1, std::memory_order_relaxed);
  t.tid = host_tid;
  t.name = name;
  t.a0 = a0;
  t.a1 = a1;
  t.ns = mono_ns();
  t.seq.store(s + 2, std::memory_order_release);
}

void trace_dump(const char* why, int count) {
  const uint32_t next = g_trace_next.load(std::memory_order_relaxed);
  const uint32_t have = next < kTraceSlots ? next : kTraceSlots;
  if (count > static_cast<int>(have)) count = static_cast<int>(have);
  logf("ikernel: %s: the last %u traps entered, oldest first:", why, static_cast<unsigned>(count));
  const int64_t now = mono_ns();
  for (int k = count; k > 0; --k) {
    const uint32_t i = (next - static_cast<uint32_t>(k)) % kTraceSlots;
    const TraceSlot& t = g_trace[i];
    const uint64_t s1 = t.seq.load(std::memory_order_acquire);
    if (s1 == 0 || (s1 & 1)) continue;
    const int tid = t.tid;
    const char* name = t.name;
    const uint64_t a0 = t.a0, a1 = t.a1;
    const int64_t ns = t.ns;
    if (t.seq.load(std::memory_order_acquire) != s1) continue;
    const long ms = static_cast<long>((now - ns) / 1000000);
    logf("ikernel:   tid %d %.3f s ago %s(%#llx, %#llx)", tid, static_cast<double>(ms) / 1000.0,
         name ? name : "?", static_cast<unsigned long long>(a0), static_cast<unsigned long long>(a1));
  }
}

}  // namespace idroid
