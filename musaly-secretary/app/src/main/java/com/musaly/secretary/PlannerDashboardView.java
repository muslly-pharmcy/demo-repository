package com.musaly.secretary;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.*;
import java.util.*;

/** Temporary review-only planning; model output stays separate from the manual planner. */
final class PlannerDashboardView extends LinearLayout {
  private static final int NAVY=0xff123740, TEAL=0xff006e63, AMBER=0xff8a4606,
      MINT=0xffdcf5ed, PAPER=0xffffffff, PALE=0xffffedce, GRAY=0xff46646e;
  private final Activity host;
  private final ConversationPanelView chatPanel;
  private final ConfirmedPlanningContext planning=new ConfirmedPlanningContext();
  private final ArrayList<ManualPlanInput.Entry> rows=new ArrayList<>();
  private final EditText title,duration,from,to,expected;
  private final Spinner priority;
  private final CheckBox required;
  private final LinearLayout taskRows,proposal;
  private final TextView count,status;
  PlannerDashboardView(Activity activity){this(activity,new PhoneModel(activity));}
  PlannerDashboardView(Activity activity,ConversationSession.LocalModel local){
    super(activity);host=activity;setOrientation(VERTICAL);setLayoutDirection(LAYOUT_DIRECTION_RTL);setSaveEnabled(false);
    chatPanel=put(this,new ConversationPanelView(host,local,this::focusManualPlanner,planning,this::invalidateProposal),10);
    LinearLayout hero=card(this,NAVY,14);
    text(hero,"خطتي اليوم",24,PAPER,true);
    text(hero,"رتّب وقتك حسب الأولوية والمدة",16,0xffbafbea,false);
    text(hero,"التخطيط الحسابي المحلي • مسودة للمراجعة",14,0xffffdc99,true);
    LinearLayout form=card(this,PAPER,14);
    text(form,"١ • وقت العمل المتاح",19,NAVY,true);
    text(form,"خطة شخص واحد في يوم واحد. اكتب الوقت بصيغة 09:30. لا نفترض وقتًا أو مدة.",15,GRAY,false);
    from=input(form,"بداية الفترة (HH:mm)");to=input(form,"نهاية الفترة (HH:mm)");
    from.setTextDirection(TEXT_DIRECTION_LTR);to.setTextDirection(TEXT_DIRECTION_LTR);
    text(form,"٢ • أضف مهامك المؤقتة",19,NAVY,true);
    expected=input(form,"عدد المهام المطلوبة");expected.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
    title=input(form,"عنوان المهمة");duration=input(form,"المدة بالدقائق");
    duration.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
    priority=new Spinner(host);priority.setContentDescription("أولوية المهمة");
    ArrayAdapter<String> choices=new ArrayAdapter<>(host,android.R.layout.simple_spinner_item,new String[]{"منخفضة","متوسطة","عالية"});
    choices.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);priority.setAdapter(choices);priority.setSelection(1);put(form,priority,8);
    required=new CheckBox(host);required.setText("مهمة ضرورية");required.setTextColor(NAVY);put(form,required,4);
    button(form,"إضافة للقائمة المؤقتة",TEAL,PAPER).setOnClickListener(v->addTask());
    text(form,"لا تدخل بيانات المرضى أو تفاصيل مالية حساسة. القائمة مؤقتة وتُفقد عند إغلاق التطبيق أو إعادة إنشاء الشاشة؛ لا تحفظ أو ترسل أي شيء.",14,GRAY,false);
    count=text(form,"",16,NAVY,true);taskRows=new LinearLayout(host);taskRows.setOrientation(VERTICAL);put(form,taskRows,6);
    status=text(form,"",15,AMBER,true);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);status.setVisibility(GONE);
    button(form,"مراجعة المدخلات واقتراح خطة",TEAL,PAPER).setOnClickListener(v->review());
    proposal=card(this,MINT,14);proposal.setVisibility(GONE);
    TextWatcher edit=new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int x){} public void onTextChanged(CharSequence s,int a,int b,int c){invalidateProposal();} public void afterTextChanged(Editable e){}};
    expected.addTextChangedListener(edit);from.addTextChangedListener(edit);to.addTextChangedListener(edit);title.addTextChangedListener(edit);duration.addTextChangedListener(edit);
    priority.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> p,View v,int n,long id){invalidateProposal();}public void onNothingSelected(AdapterView<?> p){}});
    required.setOnCheckedChangeListener((b,c)->invalidateProposal());
    renderTasks();
  }
  private void focusManualPlanner(){from.requestFocus();from.requestRectangleOnScreen(new android.graphics.Rect(0,0,from.getWidth(),from.getHeight()));}
  void acceptConversation(String text){chatPanel.acceptFromHome(text);}
  void modelResult(int result,android.content.Intent data){chatPanel.modelResult(result,data);}
  void pauseChat(){chatPanel.cancelPending();}
  void refreshChat(){chatPanel.refreshStatus();}
  void closeChat(){chatPanel.closePanel();}
  private int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
  private GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
  private <T extends View>T put(LinearLayout parent,T v,int gap){LayoutParams lp=new LayoutParams(-1,-2);lp.topMargin=dp(gap);parent.addView(v,lp);return v;}
  private LinearLayout card(LinearLayout parent,int color,int pad){LinearLayout v=new LinearLayout(host);v.setOrientation(VERTICAL);v.setPadding(dp(pad),dp(pad),dp(pad),dp(pad));v.setBackground(bg(color,20));return put(parent,v,10);}
  private TextView text(LinearLayout parent,String value,int sp,int color,boolean bold){TextView t=new TextView(host);t.setText(value);t.setTextColor(color);t.setTextSize(sp);if(bold)t.setTypeface(Typeface.DEFAULT_BOLD);return put(parent,t,6);}
  private EditText input(LinearLayout p,String hint){EditText e=new EditText(host);e.setHint(hint);e.setContentDescription(hint);e.setSingleLine(true);e.setTextColor(NAVY);e.setHintTextColor(GRAY);e.setTextSize(16);e.setPadding(dp(12),dp(10),dp(12),dp(10));e.setBackground(bg(0xffeff5f5,12));e.setSaveEnabled(false);return put(p,e,8);}
  private Button button(LinearLayout p,String value,int color,int fg){Button b=new Button(host);b.setText(value);b.setTextColor(fg);b.setTextSize(15);b.setMinHeight(dp(48));b.setBackground(bg(color,12));return put(p,b,8);}
  private void invalidateProposal(){planning.clear();chatPanel.updatePlanningScope();if(proposal!=null){proposal.removeAllViews();proposal.setVisibility(GONE);}}
  private void showError(String message){status.setText(message);status.setVisibility(VISIBLE);}
  private String val(EditText e){return e.getText().toString();}
  private String priorityLabel(ManualPlanInput.Priority p){return p==ManualPlanInput.Priority.HIGH?"عالية":p==ManualPlanInput.Priority.LOW?"منخفضة":"متوسطة";}
  private void addTask(){
    try{
      if(rows.size()>=ConstraintPlanner.MAX_TASKS)throw new IllegalArgumentException("الحد ٦٤ مهمة");
      ManualPlanInput.Entry row=new ManualPlanInput.Entry(UUID.randomUUID().toString(),val(title),val(duration),ManualPlanInput.Priority.values()[priority.getSelectedItemPosition()],required.isChecked());
      rows.add(row);title.setText("");duration.setText("");required.setChecked(false);status.setVisibility(GONE);invalidateProposal();renderTasks();
    }catch(IllegalArgumentException e){showError(e.getMessage());}
  }
  private void renderTasks(){count.setText(getResources().getString(R.string.plan_count,rows.size()));taskRows.removeAllViews();
    for(ManualPlanInput.Entry row:rows){LinearLayout box=card(taskRows,0xffeff5f5,10);text(box,row.title,17,NAVY,true);text(box,getResources().getString(R.string.plan_row,row.minutes,priorityLabel(row.priority),row.required?" • ضرورية":""),14,GRAY,false);
      button(box,"إزالة المهمة",PALE,AMBER).setOnClickListener(v->new AlertDialog.Builder(host).setTitle("إزالة هذه المهمة المؤقتة؟").setMessage(row.title).setNegativeButton("إلغاء",null).setPositiveButton("إزالة",(d,i)->{rows.remove(row);invalidateProposal();renderTasks();}).show());}
  }
  private void review(){
    invalidateProposal();status.setVisibility(GONE);
    if(!val(title).trim().isEmpty()||!val(duration).trim().isEmpty()){showError("أضف المهمة الجاري إدخالها أو امسح حقولها أولًا");return;}
    if(rows.isEmpty()){showError("أضف مهمة واحدة على الأقل");return;}
    try{int start=ManualPlanInput.minute(val(from),false),end=ManualPlanInput.minute(val(to),true);if(start>=end)throw new IllegalArgumentException("النهاية يجب أن تكون بعد البداية");
      final ConfirmedPlanningContext.Review reviewed=planning.prepare(rows,val(from),val(to),val(expected));
      chatPanel.updatePlanningScope();
      final List<ManualPlanInput.Entry> confirmed=reviewed.entries;
      StringBuilder details=new StringBuilder(ManualPlanInput.time(start)+" – "+ManualPlanInput.time(end)+"\n"+reviewed.available+" دقيقة متاحة • "+reviewed.requested+" مهام • مجموع المدد "+reviewed.totalMinutes+" دقيقة\n");
      for(ManualPlanInput.Entry e:confirmed)details.append("\n• ").append(e.title).append(" — ").append(e.minutes).append(" د — ").append(priorityLabel(e.priority)).append(e.required?" — ضرورية":"");
      new AlertDialog.Builder(host).setTitle("راجع المدخلات قبل الاقتراح").setMessage(details.toString()).setNegativeButton("رجوع",(d,i)->discardReview(reviewed)).setOnCancelListener(d->discardReview(reviewed)).setPositiveButton("اقترح خطة",(d,i)->showPlan(reviewed)).show();
    }catch(IllegalArgumentException e){invalidateProposal();showError(e.getMessage());}
  }
  private void discardReview(ConfirmedPlanningContext.Review reviewed){planning.discard(reviewed);chatPanel.updatePlanningScope();}
  private void showPlan(ConfirmedPlanningContext.Review reviewed){
    try{ConfirmedPlanningContext.Confirmed result=planning.confirm(reviewed);chatPanel.updatePlanningScope();
      final List<ManualPlanInput.Entry> confirmed=reviewed.entries;ConstraintPlanner.Plan p=result.plan;if(p.state==ConstraintPlanner.State.CLARIFY){showError(p.clarification);return;}
      Map<String,ManualPlanInput.Entry> byId=new HashMap<>();for(ManualPlanInput.Entry e:confirmed)byId.put(e.id,e);
      proposal.removeAllViews();proposal.setVisibility(VISIBLE);
      text(proposal,"٣ • مسودة المخطط اليدوي",19,NAVY,true);text(proposal,"تُلغى هذه المسودة عند تغيير المدخلات أو مسح المحادثة.",14,GRAY,false);text(proposal,getResources().getString(R.string.plan_summary,p.personMinutes,p.slots.size()),15,TEAL,true);
      if(p.state==ConstraintPlanner.State.DRAFT_REQUIRED_UNPLACED)text(proposal,"توجد مهام ضرورية لم تتسع لها الفترة. راجع الوقت والأولوية.",15,AMBER,true);
      for(ConstraintPlanner.Slot s:p.slots){TextView clock=text(proposal,ManualPlanInput.time(s.start)+" – "+ManualPlanInput.time(s.end),16,TEAL,true);clock.setTextDirection(TEXT_DIRECTION_LTR);text(proposal,byId.get(s.taskId).title,17,NAVY,true);}
      for(ConstraintPlanner.Deferred d:p.deferred)text(proposal,getResources().getString(R.string.plan_deferred,byId.get(d.taskId).title,d.reason==ConstraintPlanner.Why.NO_WINDOW?"الوقت غير كافٍ":"تحتاج مهمة سابقة"),15,AMBER,false);
      text(proposal,"هذا اقتراح حسابي حسب مدخلاتك، وليس رد نموذج ذكاء اصطناعي أو خطة مثالية. لا تحفظ مهامًا ولا تضبط تنبيهًا.",14,GRAY,false);
    }catch(IllegalArgumentException e){invalidateProposal();showError(e.getMessage());}catch(RuntimeException e){invalidateProposal();showError("تعذر إعداد خطة صالحة. راجع المدخلات.");}
  }
}

