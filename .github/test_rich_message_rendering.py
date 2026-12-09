#!/usr/bin/env python3
"""Offline rich-message rendering regressions (Python 3 + JDK 17 or newer).

Run: python3 .github/test_rich_message_rendering.py

Compiles the complete, verbatim production summary methods, group unwrap methods,
and RichDocumentBlock with recording Android/file-loader stubs. No Gradle, Android
SDK, network, account, or real downloads are used. The tests cover text/control
flow and source-level layout contracts, not pixel rendering or Android intents.
"""
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java/org/telegram"
LAYOUT = (JAVA / "messenger/RichMessageLayout.java").read_text(encoding="utf-8")
MESSAGE = (JAVA / "messenger/MessageObject.java").read_text(encoding="utf-8")
MODELS = (JAVA / "tgnet/tl/TL_iv.java").read_text(encoding="utf-8")
NON_CODE = re.compile(r'//[^\n]*|/\*[\s\S]*?\*/|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'')


def java_block(source, declaration):
    masked = NON_CODE.sub(lambda m: re.sub(r"[^\n]", " ", m.group()), source)
    starts = [m.start() for m in re.finditer(re.escape(declaration), masked)]
    if len(starts) != 1:
        raise AssertionError(f"Expected one declaration {declaration!r}, got {len(starts)}")
    start = starts[0]
    opening = masked.index("{", start)
    depth = 0
    for end in range(opening, len(masked)):
        depth += (masked[end] == "{") - (masked[end] == "}")
        if depth == 0:
            return source[start:end + 1]
    raise AssertionError(f"Unclosed declaration: {declaration}")


SUMMARY_SIGNATURES = [
    "public static CharSequence formatRichMessage(TL_iv.RichMessage richMessage, boolean isOut)",
    "public static CharSequence formatRichMessage(TL_iv.RichMessage richMessage, boolean isOut, boolean photoViewer, int maxLength)",
    "public static boolean isBlueBlock(TL_iv.PageBlock block)",
    "public static SpannableStringBuilder span(String str, int icon)",
    "public static SpannableStringBuilder checkboxSpan(boolean enabled)",
    "public static CharSequence formatRichBlock(TL_iv.PageBlock block, boolean isOut, boolean photoViewer, int maxLength, SpannableStringBuilder out, TL_iv.RichMessage richMessage)",
    "public static CharSequence formatRichText(TL_iv.RichText text, boolean isOut, boolean photoViewer, int maxLength, SpannableStringBuilder out, int flags)",
]


STUBS = r'''
class SpannableStringBuilder implements CharSequence {
    final StringBuilder value = new StringBuilder();
    final ArrayList<Object[]> spans = new ArrayList<>();
    SpannableStringBuilder() {}
    SpannableStringBuilder(CharSequence s) { append(s); }
    public SpannableStringBuilder append(CharSequence s) { value.append(s); return this; }
    public SpannableStringBuilder delete(int start, int end) { value.delete(start, end); return this; }
    public void setSpan(Object span, int start, int end, int flags) { spans.add(new Object[]{span, start, end}); }
    public int length() { return value.length(); }
    public char charAt(int i) { return value.charAt(i); }
    public CharSequence subSequence(int start, int end) { return value.substring(start, end); }
    public String toString() { return value.toString(); }
}
class Spanned { static final int SPAN_EXCLUSIVE_EXCLUSIVE = 33; }
class ColoredImageSpan { ColoredImageSpan(int id) {} }
class TextStyleSpan {
    static final int FLAG_STYLE_BOLD=1, FLAG_STYLE_ITALIC=2, FLAG_STYLE_UNDERLINE=4,
        FLAG_STYLE_STRIKE=8, FLAG_STYLE_MONO=16, FLAG_STYLE_SPOILER=32;
    static class TextStyleRun { int flags; }
    final TextStyleRun run;
    TextStyleSpan(TextStyleRun r) { run = r; }
}
class URLSpanBrowser { URLSpanBrowser(String s, Object r) {} }
class URLSpanReplacement { URLSpanReplacement(String s, Object r) {} }
class URLSpanNoUnderline { URLSpanNoUnderline(String s, Object r) {} }
class PhoneFormat { static String stripExceptNumbers(String s) { return s.replaceAll("[^0-9]", ""); } }
class TextUtils {
    static boolean isEmpty(CharSequence s) { return s == null || s.length() == 0; }
    enum TruncateAt { END }
    static CharSequence ellipsize(CharSequence s, TextPaint p, int width, TruncateAt t) { return s; }
}
class LocaleController { static String getString(int id) { return R.labels.getOrDefault(id, "label-"+id); } }
class TLRPC {
    static class Document {
        long id, size;
        String name = "", mime_type = "application/octet-stream";
        ArrayList<DocumentAttribute> attributes = new ArrayList<>();
        ArrayList<PhotoSize> thumbs = new ArrayList<>();
    }
    static class DocumentAttribute { String file_name, title, performer; }
    static class TL_documentAttributeFilename extends DocumentAttribute {}
    static class TL_documentAttributeAudio extends DocumentAttribute {}
    static class PhotoSize {}
}
class Context {}
class ContextWrapper extends Context {
    Context base;
    ContextWrapper(Context base) { this.base = base; }
    Context getBaseContext() { return base; }
}
class Activity extends ContextWrapper { Activity() { super(new Context()); } }
class View {
    Context context;
    int invalidates, clicks;
    View(Context c) { context = c; }
    Context getContext() { return context; }
    void invalidate() { invalidates++; }
    void playSoundEffect(int sound) { clicks++; }
}
class SoundEffectConstants { static final int CLICK = 1; }
class MotionEvent {
    static final int ACTION_DOWN=0, ACTION_UP=1, ACTION_MOVE=2, ACTION_CANCEL=3;
    int action; float x,y;
    MotionEvent(int action, float x, float y) { this.action=action; this.x=x; this.y=y; }
    int getActionMasked() { return action; }
    float getX() { return x; }
    float getY() { return y; }
}
class Rect {
    int left, top, right, bottom;
    Rect() {}
    Rect(int l, int t, int r, int b) { left=l; top=t; right=r; bottom=b; }
    Rect(Rect r) { this(r.left,r.top,r.right,r.bottom); }
}
class Paint {
    static final int ANTI_ALIAS_FLAG=1;
    Paint(int flags) {}
    void setColor(int c) {}
}
class TextPaint extends Paint {
    TextPaint(int flags) { super(flags); }
    void setTextSize(int n) {}
    void setTypeface(Object t) {}
    float measureText(String s) { return s.length()*8f; }
}
class Layout { enum Alignment { ALIGN_NORMAL } }
class StaticLayout {
    CharSequence text; int width;
    StaticLayout(CharSequence text, TextPaint p, int w, Layout.Alignment a, float s, float e, boolean pad) { this.text=text; width=w; }
    int getHeight() { return 18; }
    int getLineCount() { return 1; }
    float getLineWidth(int line) { return Math.min(width,text.length()*8); }
    void draw(Canvas c) {}
}
class Canvas {
    void save() {}
    void restore() {}
    void translate(int x, int y) {}
    void drawRoundRect(int l,int t,int r,int b,int rx,int ry,Paint p) {}
}
class ImageReceiver {
    View parent; boolean attached;
    void setRoundRadius(int r) {}
    void setAllowLoadingOnAttachedOnly(boolean b) {}
    void setImageCoords(int x,int y,int w,int h) {}
    void setImage(ImageLocation image,String filter,Object thumb,String ext,Object parent,int type) {}
    boolean draw(Canvas c) { return false; }
    void setParentView(View p) { parent=p; }
    void onAttachedToWindow() { attached=true; }
    void onDetachedFromWindow() { attached=false; }
}
class ImageLocation { static ImageLocation getForDocument(TLRPC.PhotoSize p, TLRPC.Document d) { return new ImageLocation(); } }
class ImageLoader {
    static final ImageLoader INSTANCE=new ImageLoader();
    Float progress;
    static ImageLoader getInstance() { return INSTANCE; }
    Float getFileProgress(String name) { return progress; }
    static Object createStripedBitmap(Object thumbs) { return null; }
}
class RadialProgress2 {
    View parent; int icon; float progress;
    RadialProgress2(View p) { parent=p; }
    void setCircleRadius(int r) {}
    void setProgressRect(int l,int t,int r,int b) {}
    void setColorKeys(int a,int b,int c,int d) {}
    void setProgressColor(int c) {}
    void setProgress(float p, boolean animated) { progress=p; }
    void setIcon(int i,boolean transition,boolean animated) { icon=i; }
    void setParent(View p) { parent=p; }
    void draw(Canvas c) {}
}
class MediaActionDrawable { static final int ICON_NONE=0, ICON_FILE=1, ICON_DOWNLOAD=2, ICON_CANCEL=3; }
class DownloadController {
    interface FileDownloadProgressListener {
        int getObserverTag();
        void onFailedDownload(String name,boolean canceled);
        void onSuccessDownload(String name);
        void onProgressUpload(String name,long uploaded,long total,boolean encrypted);
        void onProgressDownload(String name,long size,long total);
    }
    static final DownloadController INSTANCE=new DownloadController();
    final Set<FileDownloadProgressListener> observers=new HashSet<>(); int nextTag;
    static DownloadController getInstance(int account) { return INSTANCE; }
    int generateObserverTag() { return ++nextTag; }
    void addLoadingFileObserver(String name,Object unused,FileDownloadProgressListener p) { observers.add(p); }
    void removeLoadingFileObserver(FileDownloadProgressListener p) { observers.remove(p); }
}
class FileLoader {
    static final FileLoader INSTANCE=new FileLoader();
    File stored,cached; boolean loading; int starts,cancels;
    static FileLoader getInstance(int account) { return INSTANCE; }
    static String getDocumentFileName(TLRPC.Document d) { return d == null ? "" : d.name; }
    static String getAttachFileName(TLRPC.Document d) { return d == null ? "" : "doc-"+d.id; }
    static TLRPC.PhotoSize getClosestPhotoSizeWithSize(ArrayList<TLRPC.PhotoSize> p,int s,boolean b,Object o,boolean c) { return p.isEmpty()?null:p.get(0); }
    File getPathToAttach(TLRPC.Document d,boolean cache) { return cache?cached:stored; }
    boolean isLoadingFile(String name) { return loading; }
    void loadFile(TLRPC.Document d,Object parent,int a,int b) { loading=true; starts++; }
    void cancelLoadFile(TLRPC.Document d) { loading=false; cancels++; }
}
class AndroidUtilities {
    static File opened; static Activity openActivity;
    static Object bold() { return null; }
    static String formatFileSize(long size) { return size+" B"; }
    static boolean openForView(File f,String name,String mime,Activity activity,Object provider,boolean restrict) { opened=f; openActivity=activity; return true; }
    static TLRPC.Document findDocument(ArrayList<TLRPC.Document> documents,long id) {
        for (TLRPC.Document d:documents) if(d.id==id) return d;
        return null;
    }
}
'''

ROOT_STUB = r'''
    int currentAccount, padLeft=10, padRight=10, fontSize=16, minWidth;
    Object messageObject=new Object(), resourcesProvider;
    TLRPC.Document document;
    static int dp(int n) { return n; }
    int getMinWidth() { return minWidth; }
    boolean isOut() { return false; }
    int getThemedColor(int key) { return key; }
    TLRPC.Document getDocument(long id) { return document != null && document.id==id ? document : null; }
    static class RichBlock {
        final RichMessageLayout root; final Rect padding; final int maxWidth; View view;
        RichBlock(RichMessageLayout r,Rect p,int width) { root=r; padding=new Rect(p); maxWidth=width-p.left-p.right; }
        int getHeight() { return 0; }
        int getMinWidth() { return 0; }
        int getLastLineWidth() { return 0; }
        protected void onDraw(Canvas c) {}
        boolean onTouchEvent(MotionEvent e) { return false; }
        protected void onAttachedToWindow() {}
        protected void onDetachedFromWindow() {}
        void attach(View v) { view=v; onAttachedToWindow(); }
        void detach() { view=null; onDetachedFromWindow(); }
    }
'''

HARNESS = r'''
public class RichRenderingHarness {
    static void check(boolean condition,String message) { if(!condition) throw new AssertionError(message); }
    static void equal(Object expected,Object actual,String message) { check(Objects.equals(expected,actual),message+": expected="+expected+", actual="+actual); }
    static TL_iv.textPlain plain(String value) { TL_iv.textPlain t=new TL_iv.textPlain(); t.text=value; return t; }
    static TL_iv.PageBlock paragraph(String text) { TL_iv.pageBlockParagraph p=new TL_iv.pageBlockParagraph(); p.text=plain(text); return p; }
    static TL_iv.pageBlockGroup group(TL_iv.PageBlock... blocks) { TL_iv.pageBlockGroup g=new TL_iv.pageBlockGroup(); g.blocks.addAll(Arrays.asList(blocks)); return g; }
    static TLRPC.Document document(long id,String name) { TLRPC.Document d=new TLRPC.Document(); d.id=id; d.name=name; d.size=42; return d; }
    static String summary(TL_iv.RichMessage rich,int limit) { return MessageObject.formatRichMessage(rich,false,false,limit).toString(); }
    static void summaries() {
        TL_iv.RichMessage rich=new TL_iv.RichMessage();
        TL_iv.pageBlockTitle title=new TL_iv.pageBlockTitle(); title.text=plain("Release");
        TL_iv.pageBlockDocument dmg=new TL_iv.pageBlockDocument(); dmg.document_id=11;
        TL_iv.pageBlockDocument zip=new TL_iv.pageBlockDocument(); zip.document_id=12;
        rich.documents.add(document(11,"Client.dmg")); rich.documents.add(document(12,"Client.zip"));
        TL_iv.pageBlockTable table=new TL_iv.pageBlockTable(); table.title=plain("Checksums");
        TL_iv.pageBlockBlockquoteBlocks quote=new TL_iv.pageBlockBlockquoteBlocks();
        quote.blocks.add(group(paragraph("Quoted"),group(table)));
        rich.blocks.add(group(title,group(dmg,zip),quote));
        equal("Release  📎 Client.dmg  📎 Client.zip  Quoted  ⊞ Checksums",summary(rich,1024),"nested title/files/quote/table");
        check(MessageObject.isBlueBlock(dmg),"document media classification");
        check(MessageObject.isBlueBlock(table),"table media classification preserved");
        check(!MessageObject.isBlueBlock(title),"heading is ordinary text");
        check(summary(rich,15).length()<=16,"group summary remains bounded");
        check(summary(rich,15).endsWith("…"),"group summary truncates");
        TL_iv.RichMessage empty=new TL_iv.RichMessage(); empty.blocks.add(group(group()));
        equal("",summary(empty,1024),"empty groups do not add separators");
        TL_iv.RichMessage noName=new TL_iv.RichMessage();
        noName.documents.add(document(11,"")); noName.blocks.add(dmg);
        equal("📎 Document",summary(noName,1024),"nameless document fallback");
        noName.documents.clear(); equal("",summary(noName,1024),"missing document is safe");
        equal("",MessageObject.formatRichMessage(null,false).toString(),"null message");
        TL_iv.pageBlockList list=new TL_iv.pageBlockList(); TL_iv.TL_pageListItemBlocks item=new TL_iv.TL_pageListItemBlocks();
        item.blocks.add(group(paragraph("Grouped list"),dmg)); list.items.add(item); rich.blocks.clear(); rich.blocks.add(list);
        equal("• Grouped list  📎 Client.dmg",summary(rich,1024),"group nested in list");
        TL_iv.pageBlockCover cover=new TL_iv.pageBlockCover(); cover.cover=group(paragraph("Cover")); rich.blocks.clear(); rich.blocks.add(cover);
        equal("Cover",summary(rich,1024),"group nested in cover");
    }
    static void textFallback() {
        TL_iv.textButton button=new TL_iv.textButton(); TL_iv.textBold bold=new TL_iv.textBold();
        TL_iv.textTonAddress address=new TL_iv.textTonAddress(); address.text=plain("EQ-address"); bold.text=address; button.text=bold;
        SpannableStringBuilder out=new SpannableStringBuilder();
        MessageObject.formatRichText(button,false,false,1024,out,0);
        equal("EQ-address",out.toString(),"button and TON recursively preserve text");
        check(out.spans.stream().anyMatch(s -> s[0] instanceof TextStyleSpan && ((TextStyleSpan)s[0]).run.flags==TextStyleSpan.FLAG_STYLE_BOLD),"nested style preserved");
        TL_iv.textConcat concat=new TL_iv.textConcat(); concat.texts.add(button); concat.texts.add(plain(" suffix"));
        SpannableStringBuilder shortText=new SpannableStringBuilder(); MessageObject.formatRichText(concat,false,false,5,shortText,0);
        equal("EQ-ad…",shortText.toString(),"button in concatenation obeys limit");
        button.text=null; equal("",MessageObject.formatRichText(button,false,false,1024,new SpannableStringBuilder(),0).toString(),"empty button");
    }
    static void tap(RichMessageLayout.RichDocumentBlock block,int action,float x,float y) { block.onTouchEvent(new MotionEvent(action,x,y)); }
    static void documents() throws Exception {
        FileLoader loader=FileLoader.INSTANCE; DownloadController downloads=DownloadController.INSTANCE;
        File temp=File.createTempFile("rich-doc-test-", ".zip"); temp.deleteOnExit();
        loader.stored=new File(temp+"-stored"); loader.cached=new File(temp+"-cache");
        RichMessageLayout root=new RichMessageLayout(); root.document=document(11,"Client.dmg");
        TL_iv.pageBlockDocument pb=new TL_iv.pageBlockDocument(); pb.document_id=11;
        RichMessageLayout.RichDocumentBlock block=new RichMessageLayout.RichDocumentBlock(root,new Rect(12,4,12,6),300,pb);
        check(downloads.observers.isEmpty(),"unattached layout must not retain observer");
        check(block.getMinWidth()<=300,"document min width bounded including padding");
        equal(70,block.getHeight(),"document height includes quote padding");
        equal("Client.dmg",block.titleLayout.text.toString(),"filename layout");
        equal("42 B",block.sizeLayout.text.toString(),"file size layout");
        Activity activity=new Activity(); View view=new View(new ContextWrapper(new ContextWrapper(activity)));
        block.attach(view); check(downloads.observers.contains(block),"attach subscribes");
        equal(MediaActionDrawable.ICON_DOWNLOAD,block.radialProgress.icon,"download icon");
        tap(block,MotionEvent.ACTION_DOWN,20,20); tap(block,MotionEvent.ACTION_UP,20,20);
        equal(1,loader.starts,"tap starts download"); equal(MediaActionDrawable.ICON_CANCEL,block.radialProgress.icon,"cancel icon");
        block.onProgressDownload("doc-11",25,100); equal(.25f,block.radialProgress.progress,"download progress");
        block.onProgressDownload("doc-11",25,0); equal(0f,block.radialProgress.progress,"zero-size progress safe");
        tap(block,MotionEvent.ACTION_DOWN,20,20); tap(block,MotionEvent.ACTION_UP,20,20);
        equal(1,loader.cancels,"tap cancels download");
        tap(block,MotionEvent.ACTION_DOWN,20,20); tap(block,MotionEvent.ACTION_MOVE,999,999); tap(block,MotionEvent.ACTION_UP,20,20);
        equal(1,loader.starts,"drag out does not start download");
        tap(block,MotionEvent.ACTION_DOWN,20,20); tap(block,MotionEvent.ACTION_CANCEL,20,20); tap(block,MotionEvent.ACTION_UP,20,20);
        equal(1,loader.starts,"canceled touch does not start download");
        block.onFailedDownload("doc-11",false); equal(MediaActionDrawable.ICON_DOWNLOAD,block.radialProgress.icon,"failed download resets");
        loader.cached=temp; block.onSuccessDownload("doc-11");
        check(!downloads.observers.contains(block),"success unsubscribes");
        equal(MediaActionDrawable.ICON_FILE,block.radialProgress.icon,"downloaded file icon");
        tap(block,MotionEvent.ACTION_DOWN,20,20); tap(block,MotionEvent.ACTION_UP,20,20);
        equal(temp,AndroidUtilities.opened,"opens cache file"); equal(activity,AndroidUtilities.openActivity,"unwraps activity");
        loader.stored=temp; loader.cached=new File(temp+"-missing-cache"); AndroidUtilities.opened=null;
        tap(block,MotionEvent.ACTION_DOWN,20,20); tap(block,MotionEvent.ACTION_UP,20,20);
        equal(temp,AndroidUtilities.opened,"opens downloaded non-cache file first");
        block.detach(); check(downloads.observers.isEmpty(),"detach unsubscribes");
        check(block.radialProgress.parent==null && block.previewImage.parent==null && !block.previewImage.attached,"detach releases view/thumbnail references");
        loader.stored=new File(temp+"-missing-stored"); loader.cached=new File(temp+"-missing-cache"); loader.loading=true;
        ImageLoader.INSTANCE.progress=.5f; block.attach(view);
        equal(MediaActionDrawable.ICON_CANCEL,block.radialProgress.icon,"reattach recovers active download");
        equal(.5f,block.radialProgress.progress,"reattach recovers progress"); block.detach(); loader.loading=false;
        root.document.thumbs.add(new TLRPC.PhotoSize());
        RichMessageLayout.RichDocumentBlock preview=new RichMessageLayout.RichDocumentBlock(root,new Rect(),300,pb);
        equal(106,preview.getHeight(),"preview document height"); preview.attach(view); preview.onDraw(new Canvas()); preview.detach();
        root.document=null;
        RichMessageLayout.RichDocumentBlock missing=new RichMessageLayout.RichDocumentBlock(root,new Rect(),300,pb);
        missing.attach(view); missing.onDraw(new Canvas()); check(downloads.observers.isEmpty(),"missing document has no observer");
        check(!missing.onTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN,20,20)),"missing document not interactive"); missing.detach();
        ContextWrapper broken=new ContextWrapper(null); broken.base=broken;
        check(RichMessageLayout.RichDocumentBlock.findActivity(broken)==null,"self-wrapped context terminates");
        temp.delete();
    }
    public static void main(String[] args) throws Exception {
        summaries(); textFallback(); documents();
        System.out.println("PASS: production summaries, recursive text, document download/open/lifecycle");
    }
}
'''


def build_java():
    summary = "\n".join(java_block(MESSAGE, s) for s in SUMMARY_SIGNATURES)
    document = java_block(LAYOUT, "public static class RichDocumentBlock extends RichBlock")
    # Test instrumentation exposes private members to the harness; method bodies
    # are not rewritten. javac nestmate access then uses the exact production body.
    document = document.replace("private ", "")
    unwrap = "\n".join(java_block(MODELS, s) for s in [
        "public static ArrayList<PageBlock> unwrap(ArrayList<PageBlock> blocks)",
        "private static void unwrap(ArrayList<PageBlock> blocks, ArrayList<PageBlock> out)",
    ])
    resources = sorted(set(re.findall(r"R\.(string|drawable)\.(\w+)", summary + document)))
    resource_types = {}
    for i, (kind, name) in enumerate(resources, 1):
        resource_types.setdefault(kind, []).append(f"static final int {name}={i};")
    r = "class R { static final HashMap<Integer,String> labels=new HashMap<>();\n"
    r += "\n".join("static class " + kind + " {" + "".join(fields) + "}" for kind, fields in resource_types.items())
    r += ' static { labels.put(string.AttachDocument,"Document"); } }\n'
    keys = sorted(set(re.findall(r"Theme\.(key_\w+)", document)))
    theme = "class Theme {" + "".join(f"static final int {name}={i};" for i, name in enumerate(keys)) + "}\n"
    blocks = sorted(set(re.findall(r"TL_iv\.(pageBlock\w+)", summary + document)))
    richtexts = sorted(set(re.findall(r"TL_iv\.(text\w+)", summary)))
    tl = r'''class TL_iv {
        static class RichMessage { ArrayList<PageBlock> blocks=new ArrayList<>(); ArrayList<TLRPC.Document> documents=new ArrayList<>(); }
        static class PageCaption { RichText text, credit; }
        static class RichText { RichText text; String url,email,phone; ArrayList<RichText> texts=new ArrayList<>(); }
        static class PageBlock {
            RichText text,title,author; PageCaption caption; PageBlock cover;
            long audio_id,document_id; ArrayList<PageBlock> blocks=new ArrayList<>();
        }
        static class PageListItem { boolean checkbox,checked; RichText text; ArrayList<PageBlock> blocks=new ArrayList<>(); }
        static class TL_pageListItemText extends PageListItem {}
        static class TL_pageListItemBlocks extends PageListItem {}
        static class PageListOrderedItem extends PageListItem { String num="1"; }
        static class TL_pageListOrderedItemText extends PageListOrderedItem {}
        static class TL_pageListOrderedItemBlocks extends PageListOrderedItem {}
    '''
    for name in richtexts:
        tl += f"static class {name} extends RichText {{" + ("String text;" if name == "textPlain" else "") + "}\n"
    for name in blocks:
        body = unwrap if name == "pageBlockGroup" else ""
        if name == "pageBlockList":
            body += "ArrayList<PageListItem> items=new ArrayList<>();"
        elif name == "pageBlockOrderedList":
            body += "ArrayList<PageListOrderedItem> items=new ArrayList<>();"
        tl += f"static class {name} extends PageBlock {{" + body + "}\n"
    tl += "}\n"
    message = "class MessageObject {\n" + summary + r'''
        static String getString(int id) { return LocaleController.getString(id); }
        static <T> T find(ArrayList<?> values,Class<T> cls) {
            for(Object value:values) if(cls.isInstance(value)) return cls.cast(value);
            return null;
        }
        static boolean isDocumentHasThumb(TLRPC.Document d) { return d!=null&&!d.thumbs.isEmpty(); }
    }
    '''
    return "import java.util.*;\nimport java.io.*;\n" + STUBS + r + theme + tl + message + "class RichMessageLayout {\n" + ROOT_STUB + document + "}\n" + HARNESS


class RichMessageRenderingRegression(unittest.TestCase):
    def test_production_summary_and_document_control_flow(self):
        self.assertIsNotNone(shutil.which("javac"), "JDK 17+ is required for production extraction tests")
        with tempfile.TemporaryDirectory(prefix="rich-rendering-") as directory:
            source = Path(directory) / "RichRenderingHarness.java"
            source.write_text(build_java(), encoding="utf-8")
            compile_result = subprocess.run(["javac", "--release", "17", "-encoding", "UTF-8", str(source)], capture_output=True, text=True)
            self.assertEqual(0, compile_result.returncode, compile_result.stdout + compile_result.stderr)
            result = subprocess.run(["java", "-cp", directory, "RichRenderingHarness"], capture_output=True, text=True, timeout=20)
            self.assertEqual(0, result.returncode, result.stdout + result.stderr)
            self.assertIn("PASS: production", result.stdout)
            print(result.stdout.strip())

    def test_group_recursion_preserves_layout_context(self):
        emit = java_block(LAYOUT, "private RichBlock emitBlock(TL_iv.PageBlock pageBlock, int level, Rect padding, int textFlags)")
        group = java_block(emit, "if (pageBlock instanceof TL_iv.pageBlockGroup)")
        self.assertIn("emitBlock(group.blocks.get(i), level, new Rect(padding), textFlags)", group)
        self.assertNotIn("level++", group)
        self.assertNotIn("new RichTextBlock", group)

    def test_document_dispatch_keeps_caption_and_excludes_unavailable_menu(self):
        emit = java_block(LAYOUT, "private RichBlock emitBlock(TL_iv.PageBlock pageBlock, int level, Rect padding, int textFlags)")
        branch = java_block(emit, "if (pageBlock instanceof TL_iv.pageBlockDocument)")
        self.assertIn("new RichDocumentBlock(this, padding, maxWidth, document)", branch)
        self.assertIn("emitCaption(document.caption, padding, textFlags)", branch)
        document = java_block(LAYOUT, "public static class RichDocumentBlock extends RichBlock")
        for unavailable in ("didPressRichDocumentOptions", "canSaveRichDocument", "getCellBounds", "getThemedDrawable", "optionsHit", "optionsPressed"):
            self.assertNotIn(unavailable, document)
        self.assertIn("import android.app.Activity;", LAYOUT)
        self.assertIn("import android.content.ContextWrapper;", LAYOUT)

    def test_existing_quote_table_caption_contracts_are_preserved(self):
        emit = java_block(LAYOUT, "private RichBlock emitBlock(TL_iv.PageBlock pageBlock, int level, Rect padding, int textFlags)")
        quote = java_block(emit, "if (pageBlock instanceof TL_iv.pageBlockBlockquoteBlocks)")
        self.assertIn("for (int i = 0; i < quote.blocks.size(); ++i)", quote)
        self.assertIn("setBlockFlags(textFlags, TEXT_FLAG_BLOCK_QUOTE)", quote)
        self.assertIn("TEXT_FLAG_BLOCK_QUOTE_CAPTION", quote)
        self.assertIn("quotes.add(new QuoteBackground", quote)
        table = java_block(emit, "if (pageBlock instanceof TL_iv.pageBlockTable)")
        self.assertIn("new RichTableBlock(this, padding, maxWidth", table)
        caption = java_block(LAYOUT, "private void emitCaption(TL_iv.PageCaption caption, Rect padding, int textFlags)")
        self.assertIn("formatText(caption.text, flags)", caption)
        self.assertIn("formatText(caption.credit, flags)", caption)
        self.assertIn("new RichCaptionBlock(this, padding, maxWidth, text, credit)", caption)

    def test_layout_button_is_text_fallback_not_fake_interaction(self):
        method = java_block(LAYOUT, "public CharSequence formatText(TL_iv.RichText text, SpannableStringBuilder out, int flags)")
        fallback = java_block(method, "if (text instanceof TL_iv.textButton || text instanceof TL_iv.textTonAddress)")
        self.assertIn("formatText(text.text, out, flags)", fallback)
        self.assertNotIn("RichButtonSpan", fallback)
        self.assertNotIn("URLSpan", fallback)
        self.assertIn("RichMessageTransHelper.getCachedTranslation(messageObject, plainText)", method)


if __name__ == "__main__":
    unittest.main(verbosity=2)
