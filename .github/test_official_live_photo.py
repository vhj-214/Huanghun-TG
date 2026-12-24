#!/usr/bin/env python3
"""Telegram 13.4.6 live-photo regression tests.

Run: python3 .github/test_official_live_photo.py
Requires Java (including jdk.compiler), and Guava/kxml2 jars in the Gradle cache
or LIVE_PHOTO_TEST_CLASSPATH. No Android SDK, emulator, network or APK is used.

Executable: extracts the actual PhotoEntry loading/parser/clone methods and the
actual deferred-click block, and compiles them alongside the unmodified production
HEIF, XMP and XML-helper classes. Dispatch/UI/Exif and unrelated Android types are
small test adapters. Exif only supplies fixture XMP (or injected failures); this
DOES NOT test AndroidX Exif decoding, real Android loopers, rendering or playback.
Source-only checks are in SourceIntegrationTest, explicitly separate from JVM tests.
"""
from pathlib import Path
import os
import shutil
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"
MEDIA = JAVA / "org/telegram/messenger/MediaController.java"
LAYOUT = JAVA / "org/telegram/ui/Components/ChatAttachAlertPhotoLayout.java"
EXO = "com/google/android/exoplayer2/"


def java_block(source, marker):
    """Return a Java block, ignoring braces inside comments and string literals."""
    start = source.index(marker)
    opening = source.index("{", start)
    depth, i, state = 0, opening, None
    while i < len(source):
        c, n = source[i], source[i:i + 2]
        if state in ('"', "'"):
            if c == "\\":
                i += 2
                continue
            if c == state:
                state = None
        elif state == "//":
            if c == "\n":
                state = None
        elif state == "/*":
            if n == "*/":
                state = None
                i += 2
                continue
        elif n in ("//", "/*"):
            state = n
            i += 2
            continue
        elif c in ('"', "'"):
            state = c
        elif c == "{":
            depth += 1
        elif c == "}":
            depth -= 1
            if depth == 0:
                return source[start:i + 1]
        i += 1
    raise AssertionError("Unterminated production block: " + marker)


STUBS = {
    "androidx/annotation/Nullable.java": "package androidx.annotation; public @interface Nullable {}",
    "android/graphics/drawable/BitmapDrawable.java": "package android.graphics.drawable; public class BitmapDrawable {}",
    "android/util/Pair.java": "package android.util; public class Pair<A,B>{ public A first; public B second; }",
    "org/telegram/tgnet/TLRPC.java": "package org.telegram.tgnet; public class TLRPC { public static class VideoSize {} }",
    "org/telegram/messenger/SharedConfig.java": "package org.telegram.messenger; public class SharedConfig { public static boolean photoLiveDefault=true; }",
    "org/telegram/messenger/FileLog.java": """package org.telegram.messenger;
import java.util.concurrent.atomic.AtomicInteger;
public class FileLog { public static AtomicInteger parses=new AtomicInteger(), errors=new AtomicInteger();
public static void e(Exception e){errors.incrementAndGet();} public static void d(String s){parses.incrementAndGet();} }""",
    "org/telegram/messenger/AndroidUtilities.java": """package org.telegram.messenger;
import java.util.concurrent.ConcurrentLinkedQueue;
public class AndroidUtilities { public static Thread uiThread=Thread.currentThread();
private static ConcurrentLinkedQueue<Runnable> pending=new ConcurrentLinkedQueue<>();
public static void runOnUIThread(Runnable r){pending.add(r);}
public static void drain(){if(Thread.currentThread()!=uiThread)throw new AssertionError("not UI");
Runnable r;while((r=pending.poll())!=null)r.run();} }""",
    "org/telegram/messenger/DispatchQueue.java": """package org.telegram.messenger;
import java.util.*;
public class DispatchQueue { private final String name;
private static final Map<String,ArrayDeque<Runnable>> queues=new HashMap<>();
public DispatchQueue(String n){name=n;synchronized(queues){queues.computeIfAbsent(n,k->new ArrayDeque<>());}}
public boolean postRunnable(Runnable r){synchronized(queues){queues.get(name).add(r);}return true;}
public void cancelRunnable(Runnable r){synchronized(queues){queues.get(name).remove(r);}}
public static int count(String n){synchronized(queues){return queues.getOrDefault(n,new ArrayDeque<>()).size();}}
public static Runnable take(String n){synchronized(queues){return queues.get(n).poll();}}
public static Thread start(String n){Runnable r=take(n);if(r==null)throw new AssertionError("empty queue "+n);
Thread t=new Thread(r,n);t.setDaemon(true);t.start();return t;}
public static void run(String n)throws Exception{Thread t=start(n);t.join(4000);if(t.isAlive())throw new AssertionError("queue blocked");}
} """,
    "androidx/exifinterface/media/ExifInterface.java": """package androidx.exifinterface.media;
import java.io.*;import java.nio.file.*;import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;import java.util.concurrent.atomic.AtomicInteger;
public class ExifInterface { public static final String TAG_XMP="XMP";
public static AtomicInteger reads=new AtomicInteger(); public static volatile CountDownLatch entered,release;
public static volatile String overrideXmp;public static volatile boolean fail;private final String xmp;
public ExifInterface(File f)throws Exception{reads.incrementAndGet();
if(entered!=null){entered.countDown();if(!release.await(4,TimeUnit.SECONDS))throw new AssertionError("unreleased Exif adapter");}
if(fail)throw new IOException("injected Exif failure");
if(overrideXmp!=null){xmp=overrideXmp;return;}
String data=new String(Files.readAllBytes(f.toPath()),StandardCharsets.UTF_8);int a=data.indexOf("<x:xmpmeta"),b=data.indexOf("</x:xmpmeta>");
xmp=a<0||b<0?null:data.substring(a,b+12);}
public String getAttribute(String name){return xmp;} }""",
    EXO + "C.java": """package com.google.android.exoplayer2;
public class C { public static final long TIME_UNSET=-9223372036854775807L;public static final int POSITION_UNSET=-1,LENGTH_UNSET=-1; }""",
    EXO + "ParserException.java": """package com.google.android.exoplayer2;
public class ParserException extends java.io.IOException {
public static ParserException createForMalformedContainer(String m,Throwable t){return new ParserException();} }""",
    EXO + "util/Log.java": "package com.google.android.exoplayer2.util; public class Log { public static void w(String t,String s,Throwable e){} }",
    EXO + "util/MimeTypes.java": "package com.google.android.exoplayer2.util; public class MimeTypes { public static final String IMAGE_JPEG=\"image/jpeg\",VIDEO_MP4=\"video/mp4\"; }",
    EXO + "metadata/mp4/MotionPhotoMetadata.java": """package com.google.android.exoplayer2.metadata.mp4;
public class MotionPhotoMetadata { public MotionPhotoMetadata(long a,long b,long c,long d,long e){} }""",
}

HARNESS = r'''
package org.telegram.messenger;
import java.io.*;import java.nio.file.*;import java.nio.charset.StandardCharsets;
import java.util.*;import java.util.concurrent.*;import java.util.concurrent.atomic.*;
import androidx.exifinterface.media.ExifInterface;
import org.telegram.messenger.MediaController.PhotoEntry;
public class LivePhotoRegression {
static final String NORMAL="livePhotoQueue",URGENT="livePhotoUrgentQueue";
static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
static void eq(long a,long b,String m){check(a==b,m+": "+a+" != "+b);}
static int pending(){return DispatchQueue.count(NORMAL)+DispatchQueue.count(URGENT);}
static void queues()throws Exception{while(pending()>0){if(DispatchQueue.count(URGENT)>0)DispatchQueue.run(URGENT);else DispatchQueue.run(NORMAL);}AndroidUtilities.drain();}
static String xmp(String flag,String attrs,String children){return "<x:xmpmeta xmlns:x='adobe:ns:meta/' xmlns:rdf='rdf' xmlns:Camera='camera' xmlns:GCamera='gcamera' xmlns:Container='container' xmlns:Item='item' xmlns:GContainer='gcontainer' xmlns:GContainerItem='gitem'><rdf:RDF><rdf:Description "+flag+"='1' "+attrs+">"+children+"</rdf:Description></rdf:RDF></x:xmpmeta>";}
static String micro(){return xmp("GCamera:MicroVideo","GCamera:MicroVideoOffset='24' GCamera:MicroVideoPresentationTimestampUs='123456'","");}
static String directory(boolean legacy){String c=legacy?"GContainer":"Container",i=legacy?"GContainerItem":"Item";
return xmp("Camera:MotionPhoto","Camera:MotionPhotoPresentationTimestampUs='654321'","<"+c+":Directory><"+c+":Item "+i+":Mime='image/jpeg' "+i+":Semantic='Primary'/><"+c+":Item "+i+":Mime='video/mp4' "+i+":Semantic='MotionPhoto' "+i+":Length='24'/></"+c+":Directory>");}
static byte[] concat(byte[]... values)throws Exception{ByteArrayOutputStream b=new ByteArrayOutputStream();for(byte[] v:values)b.write(v);return b.toByteArray();}
static byte[] numbers(int... values)throws Exception{ByteArrayOutputStream b=new ByteArrayOutputStream();DataOutputStream d=new DataOutputStream(b);for(int v:values)d.writeInt(v);return b.toByteArray();}
static byte[] shorts(int... values)throws Exception{ByteArrayOutputStream b=new ByteArrayOutputStream();DataOutputStream d=new DataOutputStream(b);for(int v:values)d.writeShort(v);return b.toByteArray();}
static byte[] bytes(String s){return s.getBytes(StandardCharsets.UTF_8);}
static byte[] box(String type,byte[] body)throws Exception{return concat(numbers(body.length+8),bytes(type),body);}
static byte[] video()throws Exception{return box("ftyp",bytes("mp42.............".substring(0,16)));}
static Path fixture(byte[] body)throws Exception{Path f=Files.createTempFile("live-photo-",".bin");f.toFile().deleteOnExit();Files.write(f,body);return f;}
static Path jpeg(String xmp)throws Exception{return fixture(concat(new byte[]{(byte)255,(byte)216,(byte)255,(byte)225},bytes(xmp),new byte[]{(byte)255,(byte)217},video()));}
static PhotoEntry entry(Path p){return new PhotoEntry(1,2,3,p.toString(),0,false,100,100,0);}
static byte[] heif(boolean withMeta,boolean withMpvd,boolean validVideo)throws Exception{
byte[] ftyp=box("ftyp",bytes("heic0000heic")),payload=validVideo?video():new byte[24];
if(!withMeta)return concat(ftyp,box("mpvd",payload));
byte[] xml=bytes(micro());
byte[] infe=box("infe",concat(numbers(0x02000000),shorts(1,0),bytes("mime"),bytes("xmp\0application/rdf+xml\0")));
byte[] iinf=box("iinf",concat(numbers(0),shorts(1),infe));
byte[] iloc=box("iloc",concat(numbers(0),shorts(0x4400,1,1,0,1),numbers(0,xml.length)));
byte[] meta=box("meta",concat(numbers(0),iinf,iloc));
int offset=ftyp.length+meta.length+8;
iloc=box("iloc",concat(numbers(0),shorts(0x4400,1,1,0,1),numbers(offset,xml.length)));
meta=box("meta",concat(numbers(0),iinf,iloc));
return concat(ftyp,meta,box("mdat",xml),withMpvd?box("mpvd",payload):payload);
}
static Runnable callback(AtomicInteger calls){return ()->{check(Thread.currentThread()==AndroidUtilities.uiThread,"callback must run on UI thread");calls.incrementAndGet();};}
static void waitFor(CountDownLatch latch)throws Exception{check(latch.await(2,TimeUnit.SECONDS),"timed out waiting for parse");}
static void join(Thread t)throws Exception{t.join(4000);check(!t.isAlive(),"thread blocked");}
public static void main(String[] args)throws Exception {
Thread.setDefaultUncaughtExceptionHandler((t,e)->{e.printStackTrace();System.exit(2);});
AndroidUtilities.uiThread=Thread.currentThread();String test=args[0];AtomicInteger calls=new AtomicInteger();
switch(test){
case "native_video_ready": {
PhotoEntry e=new PhotoEntry(0,0,0,"missing.mp4",5,true,1,1,1);
check(e.isLivePhotoLoaded(),"native video already known");check(e.loadLivePhoto(callback(calls)),"ready return");
check(!e.isLivePhoto(),"native video is not a live photo");eq(pending(),0,"no parse queued");eq(calls.get(),0,"ready contract does not call callback");break;}
case "jpeg_microvideo":case "jpeg_directory":case "jpeg_legacy_directory": {
String xml=test.equals("jpeg_microvideo")?micro():directory(test.contains("legacy"));Path p=jpeg(xml);PhotoEntry e=entry(p);
check(!e.loadLivePhoto(callback(calls)),"unknown entry queues parse");eq(calls.get(),0,"no inline callback");queues();
check(e.isLivePhotoLoaded()&&e.isLivePhoto()&&e.isVideo,"motion photo metadata");eq(e.livePhotoVideoOffset,Files.size(p)-24,"JPEG tail video offset");
eq(e.livePhotoTimestampUs,test.equals("jpeg_microvideo")?123456:654321,"presentation timestamp");eq(calls.get(),1,"callback exactly once");break;}
case "heif_mpvd":case "heif_meta_mpvd":case "heif_xmp_tail":case "heif_invalid_video": {
boolean meta=!test.equals("heif_mpvd");boolean valid=!test.equals("heif_invalid_video");
Path p=fixture(heif(meta,!test.equals("heif_xmp_tail"),valid));PhotoEntry e=entry(p);
check(!e.loadLivePhoto(callback(calls)),"queue HEIF");queues();check(e.isLivePhoto()==valid,"HEIF validation");
if(valid){eq(e.livePhotoVideoOffset,Files.size(p)-24,"HEIF video offset");eq(e.livePhotoTimestampUs,meta?123456:0,"HEIF timestamp");}
eq(ExifInterface.reads.get(),0,"valid HEIF container must not use JPEG Exif fallback");eq(calls.get(),1,"HEIF callback");break;}
case "ordinary_and_malformed": {
for(String xml:new String[]{"", "<x:xmpmeta><broken></x:xmpmeta>"}){PhotoEntry e=entry(jpeg(xml));check(!e.loadLivePhoto(callback(calls)),"queue unknown");queues();check(!e.isLivePhoto(),"not a motion photo");check(e.loadLivePhoto(callback(calls)),"negative result cached");}
eq(FileLog.parses.get(),2,"negative parse cached");eq(calls.get(),2,"one callback per queued parse");break;}
case "heif_exception_exif_fallback": {
PhotoEntry e=entry(Path.of("/no-such-live-photo-test-file"));ExifInterface.overrideXmp=micro();
check(!e.loadLivePhoto(callback(calls)),"queue missing file with injected Exif result");queues();
check(e.isLivePhoto(),"HEIF I/O exception still attempts Exif fallback");eq(e.livePhotoTimestampUs,123456,"fallback timestamp");check(FileLog.errors.get()>0,"HEIF exception logged");break;}
case "exif_exception_completion": {
PhotoEntry e=entry(jpeg(micro()));ExifInterface.fail=true;
e.loadLivePhoto(callback(calls));queues();check(!e.isLivePhoto(),"Exif failure is negative");check(e.isLivePhotoLoaded(),"failure cached");eq(calls.get(),1,"failure callback completes");break;}
case "cached_and_completion_pending": {
PhotoEntry e=entry(jpeg(micro()));e.loadLivePhoto(callback(calls));DispatchQueue.run(NORMAL);
check(e.loadLivePhoto(callback(calls),true),"published result is immediately available before UI completion");eq(pending(),0,"no redundant urgent parse");eq(calls.get(),0,"callback still waits for UI queue");
AndroidUtilities.drain();eq(calls.get(),1,"original callback retained");eq(FileLog.parses.get(),1,"one file parse");break;}
case "concurrent_duplicate_callbacks":case "concurrent_distinct_callbacks": {
PhotoEntry e=entry(jpeg(micro()));CountDownLatch start=new CountDownLatch(1);List<Thread> ts=new ArrayList<>();Runnable same=callback(calls);
for(int i=0;i<32;i++){final int n=i;Thread t=new Thread(()->{try{start.await();e.loadLivePhoto(test.contains("distinct")?callback(calls):same,n%2==0);}catch(Exception ex){throw new AssertionError(ex);}});ts.add(t);t.start();}
start.countDown();for(Thread t:ts)join(t);eq(pending(),1,"one queued job despite concurrent loads and promotions");queues();
eq(calls.get(),test.contains("distinct")?32:1,"callbacks deduplicated by identity");eq(FileLog.parses.get(),1,"one physical parse");break;}
case "running_parse_dedup_and_sync": {
PhotoEntry e=entry(jpeg(micro()));ExifInterface.entered=new CountDownLatch(1);ExifInterface.release=new CountDownLatch(1);
e.loadLivePhoto(callback(calls));Thread worker=DispatchQueue.start(NORMAL);waitFor(ExifInterface.entered);
Thread register=new Thread(()->e.loadLivePhoto(callback(calls),true));register.start();join(register);eq(pending(),0,"urgent load does not duplicate a running parse");
check(!e.isLivePhotoLoaded(),"in-flight parse is not published");AtomicBoolean syncResult=new AtomicBoolean();Thread sync=new Thread(()->syncResult.set(e.isLivePhoto()));sync.start();
ExifInterface.release.countDown();join(worker);join(sync);check(syncResult.get(),"sync and async agree");AndroidUtilities.drain();eq(calls.get(),2,"both callbacks");eq(FileLog.parses.get(),1,"sync/async parse dedup");break;}
case "urgent_bypasses_backlog": {
PhotoEntry a=entry(jpeg("")),b=entry(jpeg(micro()));a.loadLivePhoto(null);Runnable same=callback(calls);b.loadLivePhoto(same);b.loadLivePhoto(same,true);
eq(DispatchQueue.count(NORMAL),1,"normal job removed on promotion");eq(DispatchQueue.count(URGENT),1,"one urgent job");DispatchQueue.run(URGENT);AndroidUtilities.drain();
check(b.isLivePhoto(),"tapped entry parsed first");check(!a.isLivePhotoLoaded(),"backlog did not delay tap");eq(calls.get(),1,"callback dedup across promotion");queues();break;}
case "cancel_queued_and_stale_job": {
PhotoEntry e=entry(jpeg(micro()));Runnable cb=callback(calls);e.loadLivePhoto(cb);Runnable stale=DispatchQueue.take(NORMAL);
e.cancelLoadLivePhoto(cb);e.loadLivePhoto(callback(calls));Thread t=new Thread(stale);t.start();join(t);eq(FileLog.parses.get(),0,"stale dequeued job ignored");
queues();eq(calls.get(),1,"only new request delivered");eq(FileLog.parses.get(),1,"only current job parses");break;}
case "cancel_shared_and_running": {
PhotoEntry e=entry(jpeg(micro()));AtomicInteger cancelled=new AtomicInteger();Runnable cb=callback(cancelled);e.loadLivePhoto(cb);e.loadLivePhoto(callback(calls));e.cancelLoadLivePhoto(cb);
eq(pending(),1,"another callback retains queued job");ExifInterface.entered=new CountDownLatch(1);ExifInterface.release=new CountDownLatch(1);
Thread worker=DispatchQueue.start(NORMAL);waitFor(ExifInterface.entered);e.loadLivePhoto(cb);e.cancelLoadLivePhoto(cb);
check(!e.isLivePhotoLoaded(),"cancellation cannot mark running parse as loaded");ExifInterface.release.countDown();join(worker);AndroidUtilities.drain();eq(calls.get(),1,"remaining callback");eq(cancelled.get(),0,"cancelled callbacks suppressed");break;}
case "cancel_last_then_reload": {
PhotoEntry e=entry(jpeg(micro()));Runnable cb=callback(calls);e.loadLivePhoto(cb);e.cancelLoadLivePhoto(cb);eq(pending(),0,"unneeded queued job removed");
e.loadLivePhoto(cb,true);queues();eq(calls.get(),1,"can reload after cancellation");eq(FileLog.parses.get(),1,"only reload parsed");break;}
case "callback_exception_and_reentry": {
PhotoEntry e=entry(jpeg(micro()));e.loadLivePhoto(()->{throw new IllegalStateException("bad observer");});
e.loadLivePhoto(()->{check(e.loadLivePhoto(callback(calls)),"cached reentrant call");callback(calls).run();});queues();eq(calls.get(),1,"later callback survives observer exception");eq(pending(),0,"reentry not requeued");break;}
case "clone_keeps_custom_and_metadata": {
PhotoEntry e=entry(jpeg(micro()));check(e.isLivePhoto(),"sync compatibility");e.discardLivePhoto=true;e.hasSpoiler=true;e.starsAmount=7;e.invert=2;
PhotoEntry c=e.clone();check(c.isLivePhotoLoaded()&&c.isLivePhoto()&&c.isVideo,"clone metadata");check(c.isUnalivePhoto()&&c.hasSpoiler,"custom flags");eq(c.starsAmount,7,"stars retained");eq(c.invert,2,"orientation retained");eq(c.livePhotoVideoOffset,e.livePhotoVideoOffset,"clone offset");eq(c.livePhotoTimestampUs,e.livePhotoTimestampUs,"clone timestamp");
check(c.loadLivePhoto(callback(calls)),"parsed clone immediate");eq(pending(),0,"clone no reparse");break;}
case "click_deferred_and_stale":case "click_ready_registration_race": {
ClickHarness h=new ClickHarness();PhotoEntry a=entry(jpeg(micro())),b=entry(jpeg(""));h.photos.add(a);h.photos.add(b);
if(test.contains("race")){PhotoEntry ready=new PhotoEntry(0,0,0,"unused",0,false,0,0,0){@Override public boolean isLivePhotoLoaded(){return false;}@Override public boolean loadLivePhoto(Runnable cb,boolean urgent){return true;}};h.photos.set(0,ready);h.click(new Object(),0,0,0);eq(h.proceeded,1,"already-loaded registration race proceeds immediately");break;}
h.click(new Object(),0,0,0);eq(h.proceeded,0,"viewer waits for metadata");queues();eq(h.proceeded,1,"viewer proceeds once after parse");
PhotoEntry c=entry(jpeg(micro()));h.photos.set(0,c);h.click(new Object(),0,0,0);h.photos.set(0,b);queues();eq(h.proceeded,1,"changed album item suppresses stale click");
PhotoEntry d=entry(jpeg(micro()));h.photos.set(0,d);h.click(new Object(),0,0,0);h.cancelPendingLivePhotoClick();queues();eq(h.proceeded,1,"hide/destroy cancellation suppresses pending click");
PhotoEntry f=entry(jpeg(micro()));h.photos.set(0,f);h.click(new Object(),0,0,0);h.click(new Object(),1,0,0);queues();eq(h.proceeded,2,"new tap supersedes old pending tap");break;}
default:throw new AssertionError("unknown case "+test);
}
System.out.println("OK "+test);
} }
'''

CASES = (
    "native_video_ready", "jpeg_microvideo", "jpeg_directory", "jpeg_legacy_directory",
    "heif_mpvd", "heif_meta_mpvd", "heif_xmp_tail", "heif_invalid_video",
    "ordinary_and_malformed", "heif_exception_exif_fallback", "exif_exception_completion",
    "cached_and_completion_pending", "concurrent_duplicate_callbacks", "concurrent_distinct_callbacks",
    "running_parse_dedup_and_sync", "urgent_bypasses_backlog", "cancel_queued_and_stale_job",
    "cancel_shared_and_running", "cancel_last_then_reload", "callback_exception_and_reentry",
    "clone_keeps_custom_and_metadata", "click_deferred_and_stale", "click_ready_registration_race",
)


def dependency_classpath():
    if os.environ.get("LIVE_PHOTO_TEST_CLASSPATH"):
        return os.environ["LIVE_PHOTO_TEST_CLASSPATH"]
    cache = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle")) / "caches/modules-2/files-2.1"
    jars = []
    for rel, pattern in (("net.sf.kxml/kxml2", "kxml2-*.jar"), ("com.google.guava/guava", "guava-*.jar")):
        found = sorted((cache / rel).glob("**/" + pattern))
        if not found:
            raise RuntimeError("Missing JVM test dependency " + rel + "; populate Gradle cache or set LIVE_PHOTO_TEST_CLASSPATH")
        jars.append(str(found[-1]))
    return os.pathsep.join(jars)


class ProductionJvmTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        if not shutil.which("java"):
            raise RuntimeError("Java with jdk.compiler is required; JVM tests were NOT run")
        compiler = ["javac"] if shutil.which("javac") else ["java", "com.sun.tools.javac.Main"]
        cls.temp = tempfile.TemporaryDirectory(prefix="official-live-photo-")
        cls.addClassCleanup(cls.temp.cleanup)
        work = Path(cls.temp.name)
        cls.cp = dependency_classpath()
        source = MEDIA.read_text()
        start = source.index("    public static class PhotoEntry extends MediaEditState {")
        end = source.index("        @Override\n        public String getPath()", start)
        photo = source[start:end] + "    }\n"
        files = dict(STUBS)
        files["org/telegram/messenger/MediaController.java"] = """package org.telegram.messenger;
import java.io.File;import java.util.ArrayList;import android.util.Pair;import android.graphics.drawable.BitmapDrawable;
import org.telegram.tgnet.TLRPC;import androidx.exifinterface.media.ExifInterface;
import com.google.android.exoplayer2.extractor.jpeg.*;
public class MediaController {
public static class MediaEditState { public boolean isVideo;public long livePhotoVideoOffset;
public boolean isLivePhoto(){return false;} public void copyFrom(MediaEditState s){livePhotoVideoOffset=s.livePhotoVideoOffset;} }
""" + photo + "}\n"
        for rel in ("org/telegram/messenger/HeifMotionPhoto.java", EXO + "extractor/jpeg/MotionPhotoDescription.java",
                    EXO + "extractor/jpeg/XmpMotionPhotoDescriptionParser.java", EXO + "util/XmlPullParserUtil.java"):
            files[rel] = (JAVA / rel).read_text()
        layout = LAYOUT.read_text()
        click_start = layout.index("final int originalPosition = position;")
        click_block = java_block(layout[click_start:], "if (arrayList.get(position) instanceof MediaController.PhotoEntry) {")
        cancel = java_block(layout, "private void cancelPendingLivePhotoClick()")
        files["org/telegram/messenger/ClickHarness.java"] = """package org.telegram.messenger;
import java.util.*;
class PhotoViewer {static final PhotoViewer INSTANCE=new PhotoViewer();boolean visible;
static PhotoViewer getInstance(){return INSTANCE;}boolean isVisible(){return visible;} }
class ClickHarness {
interface Listener { void onItemClick(Object view,int position,float x,float y); }
static class Alert {boolean destroyed;boolean showing=true;Object layout;
boolean isShowing(){return showing;}Object getCurrentAttachLayout(){return layout;} }
final Alert parentAlert=new Alert(); final ArrayList<Object> photos=new ArrayList<>();int proceeded;
MediaController.PhotoEntry pendingClickEntry;Runnable pendingLivePhotoClick;Listener gridItemClickListener=this::click;
ClickHarness(){parentAlert.layout=this;}ArrayList<Object> getAllPhotosArray(){return photos;}
void click(Object view,int position,float x,float y){final int originalPosition=position;
cancelPendingLivePhotoClick();ArrayList<Object> arrayList=getAllPhotosArray();
""" + click_block + "\nproceeded++;}\n" + cancel.replace("private void", "void", 1) + "\n}\n"
        files["org/telegram/messenger/LivePhotoRegression.java"] = HARNESS
        for rel, content in files.items():
            target = work / rel
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(content + "\n")
        cls.classes = work / "classes"
        result = subprocess.run([*compiler, "-encoding", "UTF-8", "-cp", cls.cp, "-d", str(cls.classes),
                                 *map(str, work.rglob("*.java"))], capture_output=True, text=True, timeout=60)
        if result.returncode:
            raise AssertionError("Production extraction did not compile:\n" + result.stdout + result.stderr)


def make_test(case):
    def test(self):
        result = subprocess.run(["java", "-cp", str(self.classes) + os.pathsep + self.cp,
                                 "org.telegram.messenger.LivePhotoRegression", case],
                                capture_output=True, text=True, timeout=15)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertIn("OK " + case, result.stdout)
    return test


for name in CASES:
    setattr(ProductionJvmTest, "test_" + name, make_test(name))


class SourceIntegrationTest(unittest.TestCase):
    """These check integration text only, not Android UI behavior."""

    def test_attach_cell_guards_draw_and_releases_callbacks(self):
        source = (JAVA / "org/telegram/ui/Cells/PhotoAttachPhotoCell.java").read_text()
        draw = java_block(source, "protected void onDraw(Canvas canvas)")
        self.assertIn("photoEntry.isLivePhotoLoaded() && photoEntry.isLivePhoto()", draw)
        self.assertIn("photoEntry.loadLivePhoto(onLivePhotoLoaded)", source)
        self.assertIn("!isParentDoFastScroll()", java_block(source, "public void setPhotoEntry(MediaController.PhotoEntry"))
        for marker in ("protected void onDetachedFromWindow()", "public void setPhotoEntry(MediaController.SearchImage"):
            self.assertIn("cancelLoadLivePhoto(onLivePhotoLoaded)", java_block(source, marker))

    def test_legacy_picker_is_async_and_cancels_rebinding(self):
        source = (JAVA / "org/telegram/ui/Cells/PhotoPickerPhotoCell.java").read_text()
        binding = java_block(source, "public void setImage(MediaController.PhotoEntry")
        self.assertIn("loadLivePhoto(onLivePhotoLoaded)", binding)
        self.assertIn("isLivePhotoLoaded() && photoEntry.isLivePhoto()", binding)
        self.assertIn("cancelLoadLivePhoto(onLivePhotoLoaded)", binding)
        self.assertIn("cancelLoadLivePhoto(onLivePhotoLoaded)", java_block(source, "protected void onDetachedFromWindow()"))

    def test_fast_scroll_and_click_lifecycle(self):
        source = LAYOUT.read_text()
        self.assertIn("onParentFastScrollFinished()", java_block(source, "public void onFinishFastScroll("))
        for marker in ("public void onDestroy()", "public void onHide()"):
            self.assertIn("cancelPendingLivePhotoClick()", java_block(source, marker))
        self.assertIn("parentAlert.getCurrentAttachLayout() != this", source)
        self.assertIn("photos.get(clickedIndex) != clickedEntry", source)
        self.assertIn("if (!clickedEntry.loadLivePhoto(onLoaded, true))", source)

    def test_media_customizations_and_async_preload_remain(self):
        source = MEDIA.read_text()
        self.assertIn("photoEntry.loadLivePhoto(null);", source)
        self.assertIn("public void resetEdit()", source)
        self.assertIn("photoEntry.discardLivePhoto = discardLivePhoto", source)
        self.assertIn("import xyz.nextalone.nagram.helper.AudioEnhance;", source)
        self.assertIn("com.google.android.exoplayer2.extractor.jpeg", source)
        self.assertNotIn("import androidx.media3", source)
        self.assertNotIn("import org.telegram.utils.gallery.GalleryStore", source)
        self.assertIn("HeifMotionPhoto.parse(new File(path))", source)
        self.assertIn("new ExifInterface(new File(path))", source)


if __name__ == "__main__":
    unittest.main(verbosity=2)
