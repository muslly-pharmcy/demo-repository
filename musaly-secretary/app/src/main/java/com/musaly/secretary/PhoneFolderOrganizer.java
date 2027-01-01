package com.musaly.secretary;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.widget.Toast;
import java.io.*;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Explicit local directory chooser and one approved non-destructive verified copy. */
final class PhoneFolderOrganizer {
    static final int FOLDER=7180,COPY=7181;
    private static final String AUTH="com.android.externalstorage.documents";
    private final Activity host;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private volatile boolean closed;
    private boolean busy;
    private Entry pending;
    private static final String[] PROJECTION={Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,
        Document.COLUMN_MIME_TYPE,Document.COLUMN_SIZE,Document.COLUMN_FLAGS};
    private static final class Entry {
        final Uri uri;final String name,mime,category;final long size;final boolean dir,virtual;
        Entry(Uri u,String n,String m,long s,int flags){
            uri=u;name=n;mime=m;size=s;dir=Document.MIME_TYPE_DIR.equals(m);
            virtual=(flags&Document.FLAG_VIRTUAL_DOCUMENT)!=0;category=FolderOrganizerCore.category(n,m);
        }
        boolean copyable(){return FolderOrganizerCore.canCopy(name,size,dir,virtual);}
        String label(){return category+" • "+name+(size<0||dir?"":" • "+size+" بايت");}
    }
    PhoneFolderOrganizer(Activity h){host=h;}
    private boolean alive(){return !closed&&!host.isDestroyed()&&!host.isFinishing();}
    private void toast(String s){if(alive())Toast.makeText(host,s,Toast.LENGTH_LONG).show();}
    private static boolean local(Uri uri){return uri!=null&&"content".equals(uri.getScheme())&&AUTH.equals(uri.getAuthority());}
    void menu(){
        if(!alive()||busy)return;
        new AlertDialog.Builder(host).setTitle("تنظيم ملفات الهاتف")
            .setMessage("اختر مجلدًا محليًا. سيعرض الوكيل أسماء وأنواع 200 عنصر مباشر كحد أقصى دون قراءة المحتوى. يمكنك اختيار ملف واحد لنسخه إلى مجلد تصنيف جديد، ولن يحذف الأصل أو يغيره. لا تُرسل الأسماء إلى نموذج الذكاء الاصطناعي.")
            .setNegativeButton("رجوع",null).setPositiveButton("اختر المجلد",(d,i)->{
                if(!alive()||busy)return;busy=true;
                Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).putExtra(Intent.EXTRA_LOCAL_ONLY,true)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                try{host.startActivityForResult(pick,FOLDER);}
                catch(RuntimeException ex){busy=false;toast("تعذر فتح منتقي المجلدات.");}
            }).show();
    }
    private static Entry row(Cursor cur,Uri uri){
        String n=cur.getString(cur.getColumnIndexOrThrow(Document.COLUMN_DISPLAY_NAME));
        String m=cur.getString(cur.getColumnIndexOrThrow(Document.COLUMN_MIME_TYPE));
        int index=cur.getColumnIndexOrThrow(Document.COLUMN_SIZE);
        long size=cur.isNull(index)?-1:cur.getLong(index);
        int flags=cur.getInt(cur.getColumnIndexOrThrow(Document.COLUMN_FLAGS));
        if(!FolderOrganizerCore.usableName(n)||m==null||m.length()>128) return null;
        return new Entry(uri,n,m,size,flags);
    }
    boolean result(int request,int result,Intent data){
        if(request!=FOLDER&&request!=COPY)return false;
        Uri uri=result==Activity.RESULT_OK&&data!=null?data.getData():null;
        if(!alive()){busy=false;pending=null;return true;}
        if(request==FOLDER){
            if(!busy||!local(uri)||!DocumentsContract.isTreeUri(uri)){busy=false;toast("اختر مجلدًا من التخزين الداخلي فقط.");return true;}
            scan(uri);
        }else{
            Entry source=pending;pending=null;
            if(!busy||source==null||!local(uri)||!DocumentsContract.isDocumentUri(host,uri)){
                busy=false;toast("أُلغي النسخ أو اخترت موقعًا غير محلي.");return true;}
            copy(source,uri);
        }
        return true;
    }
    private void scan(Uri tree){
        worker.execute(()->{
            ArrayList<Entry> list=new ArrayList<>();boolean truncated=false,ok=false;
            try {
                Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
                Set<String> seen=new HashSet<>();
                try(Cursor cur=host.getContentResolver().query(children,PROJECTION,null,null,null)){
                    if(cur==null)throw new IOException();
                    int count=0;
                    while(cur.moveToNext()){
                        if(closed)throw new IOException();
                        if(count++>=FolderOrganizerCore.MAX_ENTRIES){truncated=true;break;}
                        String id=cur.getString(cur.getColumnIndexOrThrow(Document.COLUMN_DOCUMENT_ID));
                        if(id==null||!seen.add(id))continue;
                        Entry item=row(cur,DocumentsContract.buildDocumentUriUsingTree(tree,id));
                        if(item!=null)list.add(item);
                    }
                }
                list.sort(Comparator.comparing((Entry e)->e.category).thenComparing(e->e.name,String.CASE_INSENSITIVE_ORDER));
                ok=true;
            }catch(Exception ignored){}
            final boolean complete=ok,more=truncated;
            host.runOnUiThread(()->{busy=false;if(!alive())return;
                if(!complete){toast("لم ينجح فهرس المجلد. اختر مجلدًا محليًا آخر.");return;}
                show(list,more);
            });
        });
    }
    private void show(List<Entry> entries,boolean more){
        String[] rows=entries.stream().map(Entry::label).toArray(String[]::new);
        String title="معاينة التنظيم • "+entries.size()+(more?" (أول 200 عنصر فقط)":"");
        AlertDialog.Builder b=new AlertDialog.Builder(host).setTitle(title).setNegativeButton("إغلاق",null);
        if(rows.length==0)b.setMessage("لا توجد أسماء ملفات قابلة للعرض ضمن النطاق المحدد.");
        else b.setItems(rows,(d,i)->chooseCopy(entries.get(i)));
        b.show();
    }
    private void chooseCopy(Entry e){
        if(!alive()||busy)return;
        if(!e.copyable()){toast("هذا العنصر غير قابل للنسخ هنا؛ يلزم ملف محلي معروف الحجم حتى 32 ميجابايت.");return;}
        new AlertDialog.Builder(host).setTitle("نسخ هذا الملف؟").setMessage(e.name+"\nالتصنيف المقترح: "+e.category+
            "\nاختر مكان النسخة الجديدة بنفسك. لن يُنقل الأصل أو يُحذف.")
            .setNegativeButton("إلغاء",null).setPositiveButton("اختيار مكان النسخة",(d,i)->{
                if(!alive()||busy)return;pending=e;busy=true;
                String mime=e.mime.matches("[A-Za-z0-9.+_-]+/[A-Za-z0-9.+_-]+")?e.mime:"application/octet-stream";
                Intent pick=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime)
                    .putExtra(Intent.EXTRA_TITLE,"Copy-"+e.name).putExtra(Intent.EXTRA_LOCAL_ONLY,true)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                try{host.startActivityForResult(pick,COPY);}
                catch(RuntimeException ex){pending=null;busy=false;toast("تعذر فتح منتقي الملفات.");}
            }).show();
    }
    private Entry readOne(Uri uri)throws IOException{
        try(Cursor cur=host.getContentResolver().query(uri,PROJECTION,null,null,null)){
            if(cur==null||!cur.moveToFirst())throw new IOException();
            Entry e=row(cur,uri);if(e==null||cur.moveToNext())throw new IOException();return e;
        }
    }
    private void copy(Entry original,Uri dest){
        worker.execute(()->{
            boolean ok=false;
            try{
                if(closed||!local(original.uri)||!local(dest)||
                    DocumentsContract.getDocumentId(original.uri).equals(DocumentsContract.getDocumentId(dest)))throw new IOException();
                Entry src=readOne(original.uri),target=readOne(dest);
                if(!src.copyable()||!src.name.equals(original.name)||src.size!=original.size||
                    target.dir||target.virtual||target.size!=0)throw new IOException();
                byte[] hash;
                try(InputStream in=host.getContentResolver().openInputStream(src.uri);
                    OutputStream out=host.getContentResolver().openOutputStream(dest,"w")){
                    hash=FolderOrganizerCore.copy(in,out,src.size,()->closed);
                }
                try(InputStream in=host.getContentResolver().openInputStream(dest)){
                    ok=FolderOrganizerCore.verify(in,src.size,hash,()->closed);
                }finally{Arrays.fill(hash,(byte)0);}
            }catch(Exception ignored){}
            final boolean success=ok;
            host.runOnUiThread(()->{busy=false;toast(success?"تم حفظ نسخة مطابقة؛ الأصل محفوظ.":"لم تُعتمد النسخة. قد يوجد ملف جديد ناقص؛ الأصل لم يُحذف.");});
        });
    }
    void close(){closed=true;pending=null;worker.shutdownNow();}
}