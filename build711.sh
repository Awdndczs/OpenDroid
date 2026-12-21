set -e
cd /home/user/Doubao/chats/38460038224723458/iDroidOpen11
SDK=/home/user/dev/env/android-sdk
BT=$(ls -d $SDK/build-tools/* | sort -V | tail -1)
JAR=$SDK/platforms/android-37.0/android.jar
[ -f "$JAR" ] || JAR=$SDK/platforms/android-37/android.jar
O=build/apk711
rm -rf $O && mkdir -p $O/classes $O/hidden-classes $O/dex $O/gen $O/lib/arm64-v8a
$BT/aapt2 compile --dir app/res -o $O/res.zip
$BT/aapt2 link --debug-mode -o $O/base.apk -I "$JAR" --manifest build/manifest713.xml \
  --java $O/gen --version-code 747 --version-name 0.11.747 \
  --rename-manifest-package dev.idroid.open $O/res.zip
javac --release 8 -Xlint:-options -cp "$JAR" -d $O/hidden-classes $(find app/hidden-api -name '*.java')
CP="$JAR:$O/hidden-classes"
for rj in app/libs/runtime/*.jar; do CP="$CP:$rj"; done
javac -nowarn --release 8 -Xlint:-options -cp "$CP" -d $O/classes $(find app/src $O/gen -name '*.java')
find $O/classes -name '*.class' > $O/dex-args.txt
for rj in app/libs/runtime/*.jar; do printf '%s\n' "$rj" >> $O/dex-args.txt; done
$BT/d8 --lib "$JAR" --min-api 26 --output $O/dex "@$O/dex-args.txt"
(cd $O/dex && zip -q -j ../base.apk classes.dex)
cp app/jniLibs/arm64-v8a/*.so $O/lib/arm64-v8a/
mkdir -p $O/assets
(unzip -q -o /home/user/.doubao/agent_mode/workspace/.sessions/38460038224723458/attachments/iDroid-v0.11.0.apk 'assets/*' -d $O)
cp app/assets/ipsw.txt $O/assets/ipsw.txt
(cd $O && zip -q -r base.apk lib assets)
$BT/zipalign -p -f 4 $O/base.apk $O/aligned.apk
$BT/apksigner sign --ks build/debug.keystore --ks-pass pass:android --key-pass pass:android \
  --ks-key-alias debug --out /home/user/Doubao/chats/38460038224723458/OpenDroid-0.11.747-arm64.apk $O/aligned.apk
$BT/apksigner verify /home/user/Doubao/chats/38460038224723458/OpenDroid-0.11.747-arm64.apk && echo SIGNED
$BT/aapt2 dump badging /home/user/Doubao/chats/38460038224723458/OpenDroid-0.11.747-arm64.apk | head -2
