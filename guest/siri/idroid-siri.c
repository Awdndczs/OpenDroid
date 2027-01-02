// SPDX-License-Identifier: GPL-3.0-or-later
// Modified for OpenDroid, 2027-01 (see NOTICE.md).

// Siri, asked for from the panel's Home key. Injected into SpringBoard alone (kernel/proc.cpp,
// where the status bar library goes in too), because Siri is SpringBoard's to open: it is the
// one process whose assistant can be told to come up.
//
// The panel writes /private/var/idroid/siri-request when the button is held; this deletes it and
// asks. What it tried, and what came of it, goes to /private/var/idroid/siri.log: the ways into
// Siri are private, so that log is what says which of them this system has.
//
// Built without the iOS SDK on the machine that builds this app (scripts/build-siri.sh): every
// declaration the C library would give is written out here, and the symbols are resolved in the
// process at load.

typedef void *id;
typedef void *pthread_t;

#define NULL ((void *)0)

extern id objc_getClass(const char *name);
extern void *sel_registerName(const char *name);
extern id objc_msgSend(id self, void *op, ...);
extern void *method_getName(void *method);
extern const char *sel_getName(void *sel);
extern void **class_copyMethodList(id cls, unsigned int *count);
extern void free(void *);

extern int open(const char *path, int flags, ...);
extern long write(int fd, const void *buf, unsigned long count);
extern int close(int fd);
extern int unlink(const char *path);
extern int access(const char *path, int mode);
extern int usleep(unsigned int microseconds);
extern int pthread_create(pthread_t *thread, const void *attributes, void *(*start)(void *), void *argument);
extern int pthread_detach(pthread_t thread);
extern unsigned long strlen(const char *s);

static const char *kRequest = "/private/var/idroid/siri-request";
static const char *kLog = "/private/var/idroid/siri.log";

#define F_OK_ 0
#define O_WRONLY_APPEND_CREAT 0x0009  // O_WRONLY | O_CREAT | O_APPEND

/** One line, in as many pieces as it takes: no formatting to depend on, none to get wrong. */
static void say(const char *a, const char *b, const char *c) {
    int fd = open(kLog, O_WRONLY_APPEND_CREAT, 0644);
    if (fd < 0) return;
    if (a) write(fd, a, strlen(a));
    if (b) write(fd, b, strlen(b));
    if (c) write(fd, c, strlen(c));
    write(fd, "\n", 1);
    close(fd);
}

static id msg(id object, const char *selector) {
    return ((id (*)(id, void *))objc_msgSend)(object, sel_registerName(selector));
}

static id msg1(id object, const char *selector, id argument) {
    return ((id (*)(id, void *, id))objc_msgSend)(object, sel_registerName(selector), argument);
}

static id msg1i(id object, const char *selector, long argument) {
    return ((id (*)(id, void *, long))objc_msgSend)(object, sel_registerName(selector), argument);
}

static int responds(id object, const char *selector) {
    char (*send)(id, void *, void *);
    *(void **)(&send) = (void *)objc_msgSend;
    return send(object, sel_registerName("respondsToSelector:"), sel_registerName(selector)) != 0;
}

/** Every method a class has, in the log: the names the ways into Siri go by. */
static void list(id cls, const char *title) {
    if (!cls) return;
    unsigned int count = 0;
    void **methods = class_copyMethodList(cls, &count);
    for (unsigned int i = 0; methods && i < count; i++) say(title, " - ", sel_getName(method_getName(methods[i])));
    if (methods) free(methods);
}

static void describe(const char *name) {
    id cls = objc_getClass(name);
    if (!cls) {
        say(name, ": not in this system", NULL);
        return;
    }
    list(cls, name);
    id meta = msg(cls, "class");
    if (meta && meta != cls) list(meta, name);
}

/** Asks for Siri, by whichever of the ways this system has. Leaves one it does not have alone. */
static void ask(void) {
    id optionsClass = objc_getClass("SASRequestOptions");
    id options = NULL;
    if (optionsClass) {
        options = msg(optionsClass, "new");
        // What Siri files the request under; the hardware button's own is 11 on the systems this
        // was written against, and the request is the same either way.
        if (options && responds(options, "setRequestSource:")) msg1i(options, "setRequestSource:", 11);
    }
    if (!options) {
        say("ask: no SASRequestOptions", NULL, NULL);
        describe("SASRequestOptions");
        return;
    }
    static const char *const kServices[] = {"SiriActivationService", "SASSystemState", "SiriActivation"};
    static const char *const kWays[] = {"activateWithRequestOptions:", "activateWithOptions:",
                                        "activateWithRequestOptions:completion:", "activate:"};
    for (unsigned i = 0; i < sizeof kServices / sizeof kServices[0]; i++) {
        id cls = objc_getClass(kServices[i]);
        if (!cls) continue;
        id shared = NULL;
        if (responds(cls, "sharedInstance")) shared = msg(cls, "sharedInstance");
        else if (responds(cls, "sharedService")) shared = msg(cls, "sharedService");
        else if (responds(cls, "sharedSystemState")) shared = msg(cls, "sharedSystemState");
        else if (responds(cls, "new")) shared = msg(cls, "new");
        if (!shared) continue;
        for (unsigned j = 0; j < sizeof kWays / sizeof kWays[0]; j++) {
            if (!responds(shared, kWays[j])) continue;
            say("ask: ", kServices[i], kWays[j]);
            msg1(shared, kWays[j], options);
            return;
        }
    }
    // SpringBoard's own, for the systems whose assistant controller is the one that opens it.
    id controller = objc_getClass("SBAssistantController");
    if (controller) {
        id shared = responds(controller, "sharedInstanceIfExists") ? msg(controller, "sharedInstanceIfExists")
                     : responds(controller, "sharedInstance")     ? msg(controller, "sharedInstance")
                                                                  : NULL;
        if (shared && responds(shared, "activateAssistant")) {
            say("ask: SBAssistantController -activateAssistant", NULL, NULL);
            msg(shared, "activateAssistant");
            return;
        }
    }
    say("ask: nothing to ask with", NULL, NULL);
    describe("SiriActivationService");
    describe("SASSystemState");
    describe("SBAssistantController");
}

static void *watch(void *unused) {
    (void)unused;
    // SpringBoard starts long before anything of ours asks: a slow first look costs nothing.
    usleep(300 * 1000);
    say("idroid-siri: in SpringBoard", NULL, NULL);
    for (;;) {
        if (access(kRequest, F_OK_) == 0) {
            unlink(kRequest);
            say("idroid-siri: asked", NULL, NULL);
            ask();
        }
        usleep(120 * 1000);
    }
    return NULL;
}

__attribute__((constructor)) static void start(void) {
    pthread_t thread;
    if (pthread_create(&thread, NULL, watch, NULL) == 0) pthread_detach(thread);
}
