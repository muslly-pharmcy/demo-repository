package com.musaly.secretary;
import android.app.Activity;
import android.app.AlertDialog;
import android.widget.*;
import android.graphics.Rect;
import android.view.View;
import java.util.function.Function;

/** Explicit local forms for exact durations. No permissions, I/O, model or saving. */
final class PlanningMathDialog {
    static void open(Activity host){
        new AlertDialog.Builder(host).setTitle("حسابات التخطيط الدقيقة")
          .setItems(new String[]{"وقت البدء قبل موعد ثابت","توزيع مهمتين بالتوازي","مهمتان ضروريتان ومهمة اختيارية"},(d,i)->{
             if(i==0)form(host,"موعد ثابت",new String[]{"الموعد (HH:mm)","مدة المهمة بالدقائق","فاصل قبل الموعد بالدقائق (0 إن لم يوجد)"},new boolean[]{false,true,true},a->{
                PlanningMath.Before b=PlanningMath.beforeAppointment(a[0],a[1],a[2]);
                return "ابدأ: "+ManualPlanInput.time(b.start)+"\nأنهِ المهمة: "+ManualPlanInput.time(b.finish)+"\nالموعد الثابت: "+ManualPlanInput.time(b.appointment)+" (دون تغيير)";
             });
             if(i==1)form(host,"التوزيع بالتوازي",new String[]{"الوقت المتاح من الآن","مدة مهمتك","تأخر بدء الموظف بالدقائق (0 إن لم يوجد)","مدة مهمة الموظف"},new boolean[]{true,true,true,true},a->{
                PlanningMath.Parallel p=PlanningMath.parallel(a[0],a[1],a[2],a[3]);
                return "أنت: من الآن إلى الدقيقة "+p.mineEnd+"\nالموظف: من الدقيقة "+p.workerStart+" إلى "+p.workerEnd+"\nالمدة الفعلية: "+p.elapsed+" دقيقة\nمجموع وقت العمل: "+p.personMinutes+" دقيقة\n"+(p.fits?"الوقت يكفي للمهمتين.":"الوقت لا يكفي للمهمتين.");
             });
             if(i==2)form(host,"ترتيب المهام",new String[]{"الوقت المتاح بالدقائق","مدة المهمة الضرورية الأولى","مدة المهمة الضرورية الثانية","مدة المهمة الاختيارية"},new boolean[]{true,true,true,true},a->{
                PlanningMath.Queue q=PlanningMath.queue(a[0],a[1],a[2],a[3]);
                if(!q.requiredFits)return "الضروريتان تحتاجان "+q.requiredMinutes+" دقيقة، والوقت غير كافٍ. لا تُدرج الاختيارية.";
                return "ابدأ بالضروريتين: "+q.requiredMinutes+" دقيقة\nالمتبقي: "+q.free+" دقيقة\n"+(q.optionalFits?"تتسع المهمة الاختيارية كاملة.":"أجّل الاختيارية ("+q.optionalMinutes+" دقيقة)، لا تقسمها تلقائيًا.");
             });
          }).setNegativeButton("إغلاق",null).show();
    }
    private static void form(Activity host,String title,String[] hints,boolean[] numeric,Function<String[],String> calculate){
        LinearLayout box=new LinearLayout(host);box.setOrientation(LinearLayout.VERTICAL);
        int pad=Math.round(16*host.getResources().getDisplayMetrics().density);box.setPadding(pad,pad,pad,pad);
        TextView explanation=new TextView(host);explanation.setText("املأ القيم كما هي. الحساب محلي؛ لن يُحفظ موعد أو تُنفذ مهمة.");box.addView(explanation);
        EditText[] fields=new EditText[hints.length];
        for(int i=0;i<hints.length;i++){EditText e=new EditText(host);e.setHint(hints[i]);e.setContentDescription(hints[i]);e.setSingleLine(true);e.setSaveEnabled(false);if(numeric[i])e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);else e.setInputType(android.text.InputType.TYPE_CLASS_DATETIME|android.text.InputType.TYPE_DATETIME_VARIATION_TIME);box.addView(e);fields[i]=e;}
        TextView result=new TextView(host);result.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);box.addView(result);
        ScrollView scroll=new ScrollView(host);scroll.addView(box);
        AlertDialog dialog=new AlertDialog.Builder(host).setTitle(title).setView(scroll).setNegativeButton("إغلاق",null).setPositiveButton("احسب",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String[] values=new String[fields.length];for(int i=0;i<fields.length;i++)values[i]=fields[i].getText().toString();
            try{result.setText(calculate.apply(values)+"\nهذه نتيجة حسابية، وليست تنفيذًا.");}
            catch(IllegalArgumentException ex){result.setText("راجع المدخلات: "+ex.getMessage());}
            result.requestRectangleOnScreen(new Rect(0,0,result.getWidth(),result.getHeight()));
        }));
        dialog.show();
    }
}
