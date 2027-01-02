package com.musaly.secretary;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;
import android.widget.Toast;
import android.view.WindowManager;
import java.util.List;

/** One explicitly selected number; no contact list, contact writes, call permission or retention. */
final class PhoneContactHandoff {
    static final int PICK=7190;
    static boolean start(Activity host){
        Intent picker=new Intent(Intent.ACTION_PICK).setType(ContactsContract.CommonDataKinds.Phone.CONTENT_TYPE);
        try{host.startActivityForResult(picker,PICK);return true;}
        catch(ActivityNotFoundException|SecurityException e){show(host,"اختيار الأرقام من جهات الاتصال غير متاح.");return false;}
    }
    static boolean result(Activity host,int request,int code,Intent data,boolean pending){
        if(request!=PICK)return false;
        if(!pending||code!=Activity.RESULT_OK||data==null)return true;
        Uri selected=data.getData();
        if(selected==null||!"content".equals(selected.getScheme())||!ContactsContract.AUTHORITY.equals(selected.getAuthority())){
            show(host,"تعذّر التحقق من اختيار جهة الاتصال.");return true;
        }
        if(data.getClipData()!=null && (data.getClipData().getItemCount()!=1 ||
            !selected.equals(data.getClipData().getItemAt(0).getUri()))){
            show(host,"اختر رقمًا واحدًا فقط.");return true;
        }
        List<String> path=selected.getPathSegments();
        // Only one concrete data-row URI; never a broad collection query.
        if(path.size()<2||path.size()>3||!"data".equals(path.get(0))||!path.get(path.size()-1).matches("[0-9]+")
            ||(path.size()==3&&!"phones".equals(path.get(1)))||selected.getQuery()!=null||selected.getFragment()!=null){
            show(host,"لم يُحدّد رقم واحد. افتح جهات الاتصال مجددًا.");return true;
        }
        final String number;
        try(Cursor c=host.getContentResolver().query(selected,new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER,ContactsContract.Data.MIMETYPE},null,null,null)){
            if(c==null||c.getCount()!=1||!c.moveToFirst()||!ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE.equals(c.getString(1))){show(host,"لم تُرجع جهات الاتصال رقمًا واحدًا.");return true;}
            number=ContactNumber.normalize(c.getString(0));
        }catch(RuntimeException e){show(host,"تعذّر قراءة الرقم المختار؛ افتح جهات الاتصال مباشرة.");return true;}
        AlertDialog confirmation=new AlertDialog.Builder(host).setTitle("الرقم المختار فقط")
          .setMessage(number+"\nلن يُحفظ الرقم في محادثة السكرتير أو ذاكرته. يمكن فتح شاشة الاتصال، ولن تُجرى مكالمة تلقائيًا.")
          .setNegativeButton("إلغاء",null)
          .setPositiveButton("فتح شاشة الاتصال",(d,i)->{
              try{host.startActivity(new Intent(Intent.ACTION_DIAL,Uri.fromParts("tel",number,null)));}
              catch(ActivityNotFoundException|SecurityException e){show(host,"تطبيق الاتصال غير متاح.");}
          }).create();
        if(confirmation.getWindow()!=null)confirmation.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        confirmation.show();
        return true;
    }
    private static void show(Activity host,String text){Toast.makeText(host,text,Toast.LENGTH_LONG).show();}
}
