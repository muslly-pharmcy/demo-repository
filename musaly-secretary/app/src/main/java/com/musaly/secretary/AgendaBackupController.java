package com.musaly.secretary;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.text.InputFilter;
import android.text.InputType;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/** User-initiated document picker only. Agenda backup excludes models, chat, notes and settings. */
final class AgendaBackupController {
    static final int EXPORT=7140, IMPORT=7141;
    interface Commit {boolean apply(String expected,List<Draft> merged);}
    private final Activity host;
    private final Supplier<String> snapshot;
    private final Commit commit;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private volatile boolean closed;
    private boolean busy,pickingImport;
    private byte[] pendingExport;

    AgendaBackupController(Activity host,Supplier<String> snapshot,Commit commit) {
        this.host=host;this.snapshot=snapshot;this.commit=commit;
    }
    private boolean alive(){return !closed&&!host.isFinishing()&&!host.isDestroyed();}
    private void toast(String s){if(alive())Toast.makeText(host,s,Toast.LENGTH_LONG).show();}
    private void clearExport(){if(pendingExport!=null)Arrays.fill(pendingExport,(byte)0);pendingExport=null;}
    void menu(){
        if(busy){toast("توجد عملية نسخ أو استعادة جارية.");return;}
        new AlertDialog.Builder(host).setTitle("نسخ واستعادة المهام")
            .setMessage("المهام والمسودات فقط، دون المحادثة أو النموذج أو التذكيرات. الملف مشفر؛ اختر مكانًا آمنًا على الهاتف.")
            .setPositiveButton("نسخ مشفر",(d,i)->exportPassphrase())
            .setNeutralButton("استعادة ودمج",(d,i)->pickImport())
            .setNegativeButton("إلغاء",null).show();
    }
    private interface Pass {void accepted(char[] pass);}
    private EditText field(String hint){
        EditText e=new EditText(host);e.setHint(hint);e.setContentDescription(hint);
        e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(256)});e.setSaveEnabled(false);
        return e;
    }
    private static char[] chars(EditText e){
        char[] out=new char[e.length()];e.getText().getChars(0,e.length(),out,0);return out;
    }
    private void passwordDialog(boolean creating,Pass callback){
        LinearLayout form=new LinearLayout(host);form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(24,0,24,0);
        EditText p=field("عبارة المرور (12 حرفًا فأكثر)");form.addView(p);
        EditText confirm=creating?field("تأكيد عبارة المرور"):null;
        if(confirm!=null)form.addView(confirm);
        AlertDialog dialog=new AlertDialog.Builder(host).setTitle(creating?"تشفير نسخة المهام":"فتح نسخة المهام")
            .setView(form).setMessage("لا تُحفظ عبارة المرور. فقدانها يمنع استعادة النسخة.")
            .setPositiveButton("متابعة",null).setNegativeButton("إلغاء",null).create();
        dialog.setOnDismissListener(d->{p.getText().clear();if(confirm!=null)confirm.getText().clear();});
        dialog.show();
        if(dialog.getWindow()!=null)dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(p.length()<12){p.setError("12 حرفًا على الأقل");return;}
            char[] pass=chars(p);
            if(confirm!=null){
                char[] c=chars(confirm);boolean equal=Arrays.equals(pass,c);Arrays.fill(c,'\0');
                if(!equal){Arrays.fill(pass,'\0');confirm.setError("عبارتا المرور غير متطابقتين");return;}
            }
            dialog.dismiss();callback.accepted(pass);
        });
    }
    private void exportPassphrase(){
        passwordDialog(true,pass->{
            busy=true;String raw=snapshot.get();toast("جاري تشفير المهام");
            worker.execute(()->{
                byte[] bytes=null;
                try {bytes=AgendaArchive.seal(Agenda.read(raw,""),pass);}
                catch(Exception ignored){}
                finally{Arrays.fill(pass,'\0');}
                final byte[] result=bytes;
                host.runOnUiThread(()->{
                    if(!alive()){if(result!=null)Arrays.fill(result,(byte)0);return;}
                    if(result==null){busy=false;toast("تعذّر إنشاء النسخة. لم تتغير المهام.");return;}
                    pendingExport=result;
                    Intent pick=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE,"Musaly-Agenda.musaly");
                    try{host.startActivityForResult(pick,EXPORT);}
                    catch(Exception ignored){clearExport();busy=false;toast("لا يمكن فتح منتقي الملفات.");}
                });
            });
        });
    }
    private void pickImport(){
        busy=true;pickingImport=true;
        Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try{host.startActivityForResult(pick,IMPORT);}
        catch(Exception ignored){pickingImport=false;busy=false;toast("لا يمكن فتح منتقي الملفات.");}
    }
    boolean result(int request,int result,Intent data){
        if(request!=EXPORT&&request!=IMPORT)return false;
        Uri uri=result==Activity.RESULT_OK&&data!=null?data.getData():null;
        if(uri!=null&&!"content".equals(uri.getScheme()))uri=null;
        if(request==EXPORT){
            byte[] bytes=pendingExport;pendingExport=null;
            if(uri==null||bytes==null){if(bytes!=null)Arrays.fill(bytes,(byte)0);busy=false;return true;}
            final Uri target=uri;
            worker.execute(()->{
                boolean ok=false;
                try(OutputStream out=host.getContentResolver().openOutputStream(target,"wt")){
                    if(out==null)throw new java.io.IOException("no output");out.write(bytes);out.flush();ok=true;
                }catch(Exception ignored){ok=false;} finally{Arrays.fill(bytes,(byte)0);}
                final boolean success=ok;host.runOnUiThread(()->{
                    busy=false;toast(success?"تم حفظ نسخة مهام مشفرة. احتفظ بعبارة المرور.":"فشل حفظ الملف. أعد النسخ إلى ملف جديد.");
                });
            });
        }else{
            if(!pickingImport||uri==null){pickingImport=false;busy=false;return true;}
            pickingImport=false;busy=false;final Uri source=uri;
            passwordDialog(false,pass->restore(source,pass));
        }
        return true;
    }
    private static byte[] readBounded(InputStream in) throws java.io.IOException {
        if(in==null)throw new java.io.IOException("no input");
        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buffer=new byte[8192];int n=0;
        for(;;){
            int got=in.read(buffer);if(got<0)break;
            if(got==0){int one=in.read();if(one<0)break;out.write(one);n++;}
            else{out.write(buffer,0,got);n+=got;}
            if(n>AgendaArchive.MAX_ARCHIVE)throw new java.io.IOException("too large");
        }
        return out.toByteArray();
    }
    private void restore(Uri uri,char[] pass){
        busy=true;String base=snapshot.get();toast("جاري فتح النسخة والتحقق منها");
        worker.execute(()->{
            List<Draft> proposed=null;int previous=0;byte[] data=null;
            try(InputStream in=host.getContentResolver().openInputStream(uri)){
                data=readBounded(in);
                List<Draft> current=Agenda.read(base,"");previous=current.size();
                proposed=AgendaArchive.merge(current,AgendaArchive.open(data,pass));
            }catch(Exception ignored){}
            finally{Arrays.fill(pass,'\0');if(data!=null)Arrays.fill(data,(byte)0);}
            final List<Draft> merged=proposed;final int added=merged==null?0:merged.size()-previous;
            host.runOnUiThread(()->{
                if(!alive())return;
                if(merged==null){busy=false;toast("تعذرت الاستعادة: تحقق من عبارة المرور والملف أو تعارض المهام. لم تتغير مهامك.");return;}
                if(!snapshot.get().equals(base)){busy=false;toast("تغيرت القائمة أثناء الفحص. أعد الاستعادة.");return;}
                AlertDialog dialog=new AlertDialog.Builder(host).setTitle("مراجعة دمج المهام")
                    .setMessage("سيضاف "+added+" عنصر جديد دون حذف الموجود أو تغيير عنصر متعارض. نفّذ فقط إذا وافقت.")
                    .setNegativeButton("إلغاء",null)
                    .setPositiveButton("اعتماد الدمج",(d,i)->{
                        if(!alive()||!snapshot.get().equals(base)){toast("تغيرت القائمة. أعد الاستعادة.");return;}
                        if(added==0){toast("النسخة مطابقة بالفعل؛ لم يحدث أي تغيير.");return;}
                        toast(commit.apply(base,merged)?"اكتمل دمج المهام.":"لم ينجح الحفظ. أعد المحاولة دون حذف النسخة.");
                    }).create();
                dialog.setOnDismissListener(d->busy=false);dialog.show();
            });
        });
    }
    void close(){closed=true;worker.shutdownNow();clearExport();}
}
