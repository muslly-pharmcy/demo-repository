package com.musaly.secretary;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.provider.CalendarContract;
import android.widget.Toast;
import java.util.function.BooleanSupplier;

/** Explicit native calendar draft, no calendar permissions or automatic saving. */
final class CalendarHandoff {
    static void open(Activity host,Draft task,BooleanSupplier stillPresent){
        final CalendarDraft draft;
        try{draft=CalendarDraft.fromTask(task);}
        catch(IllegalArgumentException ex){Toast.makeText(host,ex.getMessage(),Toast.LENGTH_LONG).show();return;}
        new AlertDialog.Builder(host).setTitle("مراجعة مسودة التقويم")
          .setMessage(draft.title+"\nبداية (عدن): "+Agenda.FORMAT.format(draft.start)
              +"\nنهاية (عدن): "+Agenda.FORMAT.format(draft.end)
              +"\n\nيفتح هذا الزر تطبيق التقويم بالهاتف لتراجع الموعد وتحفظه بنفسك. قد يكون التقويم مرتبطًا بحساب خارجي. لا يقرأ السكرتير تقويمك ولا يتحقق من التكرار؛ تأكد قبل الحفظ. لا ترسل بيانات مرضى أو معلومات حساسة.")
          .setNegativeButton("إلغاء",null)
          .setPositiveButton("فتح مسودة التقويم",(dialog,which)->{
             if(!stillPresent.getAsBoolean()||!draft.matches(task)){
                 Toast.makeText(host,"تغيرت المهمة؛ راجع الموعد مجددًا.",Toast.LENGTH_LONG).show();return;
             }
             Intent intent=new Intent(Intent.ACTION_INSERT,CalendarContract.Events.CONTENT_URI)
                 .putExtra(CalendarContract.Events.TITLE,draft.title)
                 .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME,draft.start.toEpochMilli())
                 .putExtra(CalendarContract.EXTRA_EVENT_END_TIME,draft.end.toEpochMilli())
                 .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY,false);
             try{host.startActivity(intent);}
             catch(ActivityNotFoundException|SecurityException ex){
                 Toast.makeText(host,"لا يوجد تطبيق تقويم متاح لاستلام المسودة. لم يُحفظ موعد.",Toast.LENGTH_LONG).show();
             }
          }).show();
    }
}
