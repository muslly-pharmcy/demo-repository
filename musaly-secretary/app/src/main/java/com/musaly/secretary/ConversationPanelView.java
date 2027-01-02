package com.musaly.secretary;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.CancellationSignal;
import android.app.AlertDialog;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Local chat panel. Only complete responses from an explicitly qualified injected provider. */
final class ConversationPanelView extends LinearLayout {
  private static final int NAVY=0xff123740,TEAL=0xff006e63,AMBER=0xff8a4606,MINT=0xffdcf5ed,PAPER=0xffffffff,PALE=0xffffedce,GRAY=0xff46646e;
  private final Activity host;
  private final ConversationSession.LocalModel model;
  private final ConversationSession session;
  private final UnifiedConversationController controller;
  private String retry="";
  private Button accept;
  private final Runnable manualHandoff,invalidatePlanning;
  private final ConfirmedPlanningContext planning;
  private final ExecutorService worker=Executors.newSingleThreadExecutor();
  private final LinearLayout transcript;
  private final TextView modelStatus,status,device,planningScope;
  private final EditText composer;
  private final Button send,stop,clear,review,recheck;
  private final CheckBox advisoryFacts;
  private ConfirmedPlanningContext.NumericFacts optedFacts;
  private boolean running,stopping,closed;
  static final int PICK=6841;
  private Button choose,abortImport,read,memory,modelSelector;
  private long startedAt;

  private String note() { return host instanceof MainActivity?((MainActivity)host).organizer.snapshot().content():""; }
  private void editNote() {
    if (running) return;
    EditText field=new EditText(host);
    field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(240)});
    field.setText(note());
    new AlertDialog.Builder(host).setTitle("ذاكرة محلية اختيارية")
        .setMessage("يضيف التطبيق الملاحظة إلى كل سؤال محلي حتى تحذفها. لا تكتب معلومات خاصة. يبدأ التعديل أو الحذف محادثة جديدة ويمسح المسودة.")
        .setView(field).setNegativeButton("رجوع",null)
        .setNeutralButton("حذف",(a,b)->storeNote(""))
        .setPositiveButton("حفظ واستخدام",(a,b)->storeNote(field.getText().toString().trim())).show();
  }
  private void storeNote(String value) {
    if (running) return;
    if(!((MainActivity)host).organizer.saveNote(value)){status.setText("تعذر تأكيد حفظ الملاحظة.");return;}
    clearChat();
    memory.setText(value.isEmpty()?"ذاكرة محلية اختيارية":"الذاكرة مفعلة • تعديل أو حذف");
  }
  private TextView fileStatus;
  private boolean picking;
  private CancellationSignal checking;
  private long epoch;
  private ConversationSession.Turn reviewedDraft;

  ConversationPanelView(Activity activity,ConversationSession.LocalModel local,Runnable handoff,ConfirmedPlanningContext confirmedPlanning,Runnable onPlanningClear){
    super(activity);host=activity;model=local;
    controller=local instanceof ModelProvider?new UnifiedConversationController((ModelProvider)local):null;
    session=new ConversationSession(controller==null?local:controller);manualHandoff=handoff;planning=confirmedPlanning;invalidatePlanning=onPlanningClear;
    setOrientation(VERTICAL);setLayoutDirection(LAYOUT_DIRECTION_RTL);setSaveEnabled(false);
    setPadding(dp(14),dp(14),dp(14),dp(14));setBackground(shape(PAPER,20));
    text(this,"سكرتير المصلي • المحادثة والمهام",21,NAVY,true);
    modelStatus=text(this,"",16,AMBER,true);
    device=text(this,"",14,GRAY,false);
    text(this,"المحادثة مؤقتة داخل التطبيق؛ لا يحفظ التطبيق الرسائل في السجلات ولا يرسلها خارجه. الرد مسودة فقط. لا تكتب بيانات المرضى أو الأسرار.",15,GRAY,false);
    fileStatus=text(this,"",14,TEAL,true);
    if(model instanceof PhoneModel)fileStatus.setText(((PhoneModel)model).resources());
    modelSelector=button("اختيار حجم النموذج",MINT,TEAL);
    modelSelector.setOnClickListener(v->selectModel());
    choose=button("اختيار نموذج من الهاتف",TEAL,PAPER);
    choose.setOnClickListener(v->pickModel());
    abortImport=button("إلغاء الفحص أو الاستيراد",PALE,AMBER);
    abortImport.setOnClickListener(v->{if(checking!=null)checking.cancel();});
    recheck=button("فحص النموذج المحفوظ",PALE,AMBER);recheck.setOnClickListener(v->checkFile(null));
    planningScope=text(this,"",15,TEAL,true);
    advisoryFacts=new CheckBox(host);advisoryFacts.setText("إضافة أرقام المخطط المؤكدة إلى الردود المحلية");advisoryFacts.setSaveEnabled(false);advisoryFacts.setChecked(false);put(this,advisoryFacts,4);
    text(this,"اختياري: يُرسل للنموذج المحلي فقط عند الإرسال. لا يتضمن أسماء المهام. تفعيل المشاركة أو إلغاؤها أو تغيير القيود يبدأ سياق محادثة جديدًا.",13,GRAY,false).setVisibility(GONE);
    transcript=new LinearLayout(host);transcript.setOrientation(VERTICAL);put(this,transcript,8);
    composer=new EditText(host);composer.setHint("اكتب ما تريد ترتيبه… (حتى ١٢٠٠ حرف)");composer.setContentDescription("نص المحادثة");composer.setTextColor(NAVY);composer.setHintTextColor(GRAY);composer.setTextSize(17);composer.setMinHeight(dp(72));composer.setMaxLines(5);composer.setSaveEnabled(false);composer.setFreezesText(false);composer.setBackground(shape(0xffeff5f5,12));composer.setPadding(dp(12),dp(10),dp(12),dp(10));put(this,composer,10);
    status=text(this,"",15,GRAY,true);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    accept=button("مراجعة القيود وتأكيد الخطة",TEAL,PAPER);
    accept.setOnClickListener(v->reviewPlan());
    send=button("إرسال",TEAL,PAPER);send.setOnClickListener(v->sendTurn());
    stop=button("إيقاف الرد",PALE,AMBER);stop.setOnClickListener(v->cancelPending());
    clear=button("مسح المحادثة",MINT,TEAL);clear.setOnClickListener(v->new AlertDialog.Builder(host).setTitle("مسح المحادثة المؤقتة؟").setMessage("يمسح التطبيق رسائل المحادثة ونص الكتابة من هذه الشاشة ومن سياق التطبيق. يزيل القيود المؤكدة ومسودة الخطة المعروضة. تبقى حقول ومهام المخطط المدخلة غير مؤكدة حتى تراجعها مجددًا. لا يضمن مسح أي نسخة لدى لوحة المفاتيح أو نظام الهاتف أو تطبيقات أخرى.").setNegativeButton("رجوع",null).setPositiveButton("مسح",(d,i)->clearChat()).show());
    memory=button(note().isEmpty()?"ذاكرة محلية اختيارية":"الذاكرة مفعلة • تعديل أو حذف",MINT,TEAL);
    memory.setOnClickListener(v->editNote());
    Button dictate=button("إملاء سؤال بالعربية",MINT,TEAL);
    dictate.setOnClickListener(v->{
      if (!running) ((MainActivity)host).dictate(words->composer.getText().append(" "+words));
    });
    read=button("قراءة المسودة أو إيقاف الصوت",MINT,TEAL);
    read.setOnClickListener(v->{if (reviewedDraft!=null) ((MainActivity)host).readOrStop(reviewedDraft.text);});
    review=button("راجع المسودة وافتح المخطط اليدوي",MINT,TEAL);review.setOnClickListener(v->reviewDraft());
    Button calculations=button("حسابات التخطيط الدقيقة",MINT,TEAL);calculations.setOnClickListener(v->{if(!closed&&!running&&checking==null&&!picking)PlanningMathDialog.open(host);});
    Button contact=button("اختيار رقم من جهات الاتصال",MINT,TEAL);
    contact.setOnClickListener(v->{if(!closed&&!running&&checking==null&&!picking&&host instanceof MainActivity)((MainActivity)host).selectPhoneContact();});
    advisoryFacts.setVisibility(GONE);
    planningScope.setVisibility(GONE);
    

    composer.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int x){}public void onTextChanged(CharSequence s,int a,int b,int c){refreshStatus();}public void afterTextChanged(Editable e){}});
    // Put the composer and its result above secondary setup controls on small screens.
    View[] first={transcript,composer,status,accept,send,dictate,stop,calculations,contact};
    for(int i=0;i<first.length;i++){removeView(first[i]);addView(first[i],i+3);}
    advisoryFacts.setOnCheckedChangeListener((b,on)->selectAdvisoryFacts(on));
    updatePlanningScope();renderHistory();refreshStatus();
  }
  private void selectModel(){
    if(closed||running||checking!=null||picking||!(model instanceof PhoneModel))return;
    PhoneModel phone=(PhoneModel)model;
    new AlertDialog.Builder(host).setTitle("نوع العقل المحلي")
      .setSingleChoiceItems(new String[]{"Qwen 0.6B • خفيف ومحدود","Qwen 4B • تجريبي، ليس معتمدًا لجودة الحوار"},phone.profile(),(d,i)->{
        d.dismiss();if(phone.profile()==i)return;
        new AlertDialog.Builder(host).setTitle("تغيير النموذج؟")
          .setMessage("تبدأ محادثة جديدة. تبقى مهامك وذاكرتك المحلية التي حفظتها. لا يُنزّل التطبيق أي ملف تلقائيًا ولا يحذف النموذج السابق.")
          .setNegativeButton("رجوع",null).setPositiveButton("تغيير",(x,y)->{if(closed||running||checking!=null||picking)return;String unsent=composer.getText().toString();phone.selectProfile(i);clearChat();composer.setText(unsent);fileStatus.setText("اختر ملف "+phone.modelFilename()+" أو افحصه إذا سبق استيراده.");refreshStatus();}).show();
      }).setNegativeButton("رجوع",null).show();
  }
  private void pickModel(){
    if(closed||running||checking!=null||picking||!(model instanceof PhoneModel))return;
    new AlertDialog.Builder(host).setTitle("استيراد نموذج محلي")
      .setMessage("اختر "+((PhoneModel)model).modelFilename()+" من التخزين الداخلي. يحتفظ التطبيق بنسخة خاصة بعد التحقق من البصمة. لا يُرسل الملف إلى أي خادم.")
      .setNegativeButton("رجوع",null).setPositiveButton("فتح الملفات",(dialog,which)->{
        if(closed||running||checking!=null)return;
        Intent open=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
          .setType("*/*").putExtra(Intent.EXTRA_LOCAL_ONLY,true).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        picking=true;
        try{host.startActivityForResult(open,PICK);}
        catch(RuntimeException e){picking=false;fileStatus.setText("تعذر فتح تطبيق الملفات.");}
      }).show();
  }
  void modelResult(int result,Intent data){
    if(!picking||closed)return;
    picking=false;
    if(result==Activity.RESULT_OK&&data!=null&&data.getData()!=null)checkFile(data.getData());
  }
  private void checkFile(Uri file){
    if(closed||running||checking!=null||!(model instanceof PhoneModel))return;
    PhoneModel phone=(PhoneModel)model;
    CancellationSignal signal=new CancellationSignal();
    checking=signal;phone.startCheck();refreshStatus();
    fileStatus.setText(file==null?"جارٍ التحقق من النموذج المحفوظ…":"جارٍ فحص الملف ونسخه…");
    worker.execute(()->{
      long[] previous={-1};
      String message=phone.prepare(file,signal,percent->{
        if(previous[0]==percent)return;
        previous[0]=percent;
        host.runOnUiThread(()->{if(!closed&&checking==signal)fileStatus.setText("استيراد النموذج  "+percent+"٪");});
      });
      host.runOnUiThread(()->{
        if(closed||checking!=signal)return;
        checking=null;fileStatus.setText(message);refreshStatus();
      });
    });
  }
  private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
  private GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
  private <T extends View>T put(LinearLayout p,T v,int gap){LayoutParams lp=new LayoutParams(-1,-2);lp.topMargin=dp(gap);p.addView(v,lp);return v;}
  private TextView text(LinearLayout p,String value,int sp,int color,boolean bold){TextView t=new TextView(host);t.setText(value);t.setTextSize(sp);t.setTextColor(color);if(bold)t.setTypeface(Typeface.DEFAULT_BOLD);t.setTextIsSelectable(false);return put(p,t,6);}
  private Button button(String label,int color,int fg){Button b=new Button(host);b.setText(label);b.setTextColor(fg);b.setTextSize(16);b.setMinHeight(dp(48));b.setBackground(shape(color,12));return put(this,b,8);}
  private ConversationSession.ModelState currentState(){try{ConversationSession.ModelState s=model==null?null:model.state();return s==null?ConversationSession.ModelState.UNAVAILABLE:s;}catch(RuntimeException|LinkageError e){return ConversationSession.ModelState.UNAVAILABLE;}}
  private boolean confirmedTransportReady(){return currentState()==ConversationSession.ModelState.READY&&ConversationSession.supportsPlanningFacts(model);}
  private void selectAdvisoryFacts(boolean enabled){
    if(closed)return;
    ConfirmedPlanningContext.Confirmed c=planning.current();
    ConfirmedPlanningContext.NumericFacts selected=enabled&&!running&&c!=null&&confirmedTransportReady()?c.numericFacts:null;
    if(enabled&&selected==null){advisoryFacts.setChecked(false);return;}
    optedFacts=selected;
    if(session.setPlanningFacts(selected)){
      epoch++;reviewedDraft=null;if(running)stopping=true;renderHistory();
      status.setText("تغيّر سياق مشاركة الأرقام؛ مُسحت المحادثة السابقة.");
    }
    refreshStatus();
  }
  void updatePlanningScope(){
    ConfirmedPlanningContext.Confirmed c=planning.current();
    if(optedFacts!=null&&(c==null||optedFacts!=c.numericFacts))advisoryFacts.setChecked(false);
    advisoryFacts.setEnabled(!closed&&(advisoryFacts.isChecked()||(!running&&c!=null&&confirmedTransportReady())));
    planningScope.setText(c==null?"لا توجد قيود تخطيط مؤكدة في سياق التطبيق. راجع المخطط اليدوي.":c.label());
    updateClearAvailability();
  }
  private void updateClearAvailability(){
    clear.setEnabled(running||!session.history().isEmpty()||composer.length()>0||planning.hasScope());
  }
  void refreshStatus(){
    if(closed)return;
    ConversationSession.ModelState state=currentState();boolean ready=state==ConversationSession.ModelState.READY;
    switch(state){case READY:modelStatus.setText("النموذج موثّق • جاهز لتلقّي سؤالك");break;case LOADING:modelStatus.setText("جارٍ تجهيز النموذج المحلي");break;case NOT_LOADED:modelStatus.setText("لم يُفحص النموذج بعد");break;default:modelStatus.setText("محرك المحادثة غير متاح في هذه النسخة");}
    modelStatus.setTextColor(ready?TEAL:AMBER);
    if((!ready||!ConversationSession.supportsPlanningFacts(model))&&advisoryFacts.isChecked()){advisoryFacts.setChecked(false);}
    advisoryFacts.setEnabled(advisoryFacts.isChecked()||(!running&&planning.current()!=null&&confirmedTransportReady()));
    ready=ready&&checking==null;
    String label=model instanceof PhoneModel?((PhoneModel)model).modelLabel():"محرك غير متاح";
    device.setText("محلي فقط • "+label+(ready?" • ردود تجريبية للمراجعة فقط.":" • إذا سبق استيراده فاختر فحص النموذج المحفوظ."));
    accept.setVisibility(!running&&reviewedDraft!=null&&controller!=null&&controller.pending()!=null?VISIBLE:GONE);
    modelSelector.setEnabled(!running&&checking==null&&!picking);
    choose.setEnabled(!running&&checking==null);
    choose.setVisibility(ready?GONE:VISIBLE);
    abortImport.setVisibility(checking==null?GONE:VISIBLE);
    recheck.setVisibility(ready?GONE:VISIBLE);
    // Local commands remain usable before model import; free text is preserved if unavailable.
    composer.setEnabled(!running&&checking==null);send.setEnabled(!running&&checking==null&&!composer.getText().toString().trim().isEmpty());stop.setEnabled(running&&!stopping);
    updateClearAvailability();
    memory.setEnabled(!running);
    read.setEnabled(!running&&reviewedDraft!=null&&session.isCurrentDraft(reviewedDraft));
    review.setEnabled(!running&&manualHandoff!=null&&reviewedDraft!=null&&session.isCurrentDraft(reviewedDraft));
    recheck.setEnabled(!running&&checking==null);
  }
  private void renderHistory(){
    transcript.removeAllViews();
    if(session.history().isEmpty())text(transcript,"لا توجد محادثة بعد.",15,GRAY,false);
    for(ConversationSession.Message m:session.history()){
      LinearLayout bubble=new LinearLayout(host);bubble.setOrientation(VERTICAL);bubble.setPadding(dp(12),dp(9),dp(12),dp(9));bubble.setBackground(shape(m.role==ConversationSession.Role.USER?0xffeff5f5:MINT,15));put(transcript,bubble,6);
      text(bubble,m.role==ConversationSession.Role.USER?"أنت":"المساعد • مسودة للمراجعة",13,m.role==ConversationSession.Role.USER?GRAY:TEAL,true);
      if(m.role==ConversationSession.Role.ASSISTANT){
        text(bubble,m.earlierContextOmitted
          ?"حالة التطبيق: سياق مؤقت؛ لم يُستخدم بعض السياق السابق. أعد ذكر القيد المهم."
          :"حالة التطبيق: سياق مؤقت؛ مسودة بلا تنفيذ.",14,GRAY,true);
        if(m.planningFactsIncluded)text(bubble,"أُضيفت أرقام مؤكدة إلى سياق النموذج المحلي؛ تحقق من التزام الرد بها.",13,GRAY,false);
      }
      text(bubble,m.text,17,NAVY,false);
    }
  }
  private String explain(ConversationSession.Status state){switch(state){case EMPTY:return "اكتب رسالة أولًا.";case TOO_LONG:return "الرسالة غير صالحة أو أطول من ١٢٠٠ حرف.";case BUSY:return "انتظر انتهاء الرد الحالي.";case CANCELLED:return "تم إيقاف الطلب، ولم يعتمد رد.";case INCOMPLETE:return "لم يكتمل الرد؛ حاول مجددًا بنفسك.";case INVALID_FINAL:return "لم يُقبل الرد النهائي؛ لم تُعرض مسودة.";case PLANNING_CONTEXT_UNAVAILABLE:return "المحرك المحلي غير معتمد لنقل حقائق التخطيط؛ لم يُعتمد رد مرتبط بالأرقام.";case MODEL_LOADING:return "النموذج قيد التجهيز.";case MODEL_NOT_LOADED:return "سؤالك محفوظ هنا. اختر نموذجًا محليًا أو افحص النموذج المحفوظ، ثم أرسل مجددًا. الأوامر المحلية المحددة تعمل بدونه.";case MODEL_UNAVAILABLE:return "النموذج غير متاح؛ استخدم التخطيط اليدوي.";default:return "تعذّر إكمال الرد. جرّب سؤالًا أقصر أو امسح المحادثة وراجع الذاكرة المتاحة.";}}
  void acceptFromHome(String text) {
    if(closed)return;
    if(running||checking!=null){status.setText("انتظر انتهاء الطلب أو الفحص ثم أعد إرسال سؤالك.");return;}
    if(composer.length()>0&&!composer.getText().toString().equals(text)){
      new AlertDialog.Builder(host).setTitle("لديك سؤال غير مرسل").setMessage("هل تستبدله بالسؤال الجديد؟").setNegativeButton("رجوع",null).setPositiveButton("استبدال",(a,b)->{composer.setText(text);sendTurn();}).show();return;
    }
    composer.setText(text);sendTurn();
  }
  private void sendTurn(){
    if(closed||running||checking!=null)return;
    UnifiedRequestRouter.Decision decision=UnifiedConversationController.route(composer.getText().toString());
    if(decision.kind==UnifiedRequestRouter.Kind.INVALID){status.setText(decision.message);return;}
    if(decision.kind==UnifiedRequestRouter.Kind.LOCAL){
      reviewedDraft=null;
      String reply=((MainActivity)host).localCommandFromConversation(decision.local);
      composer.setText("");status.setText("وظيفة محلية • "+reply);refreshStatus();return;
    }
    updatePlanningScope();
    session.setPlanningFacts(optedFacts);
    final String user=composer.getText().toString();if(controller!=null)controller.start(user);
    final ConversationSession.Turn started=session.begin(user,note());
    if(started.status!=ConversationSession.Status.STARTED){status.setText(explain(started.status));refreshStatus();return;}
    reviewedDraft=null;running=true;stopping=false;final long token=++epoch;composer.setText("");
    retry=user;
    if(controller!=null)postDelayed(()->{
      if(!closed&&running&&token==epoch){cancelPending();status.setText("انتهت المهلة. بقي السؤال للمحاولة من جديد.");}
    },controller.timeoutMillis());
    startedAt=android.os.SystemClock.elapsedRealtime();
    postDelayed(()->{
      if (!closed && running && token==epoch) status.setText("ما زال النموذج يعمل محليًا. يمكنك إيقاف الرد.");
    },20000);
    status.setText(started.earlierContextOmitted?"جارٍ إعداد الرد. تم اختصار السياق؛ أعد ذكر القيد المهم إذا لزم.":"جارٍ إعداد الرد المحلي…");refreshStatus();
    try{worker.execute(()->{
      ConversationSession.Turn result=null;
      try{result=session.run(started);}catch(RuntimeException|LinkageError error){/* generic failure only */}
      finally{final ConversationSession.Turn finished=result;host.runOnUiThread(()->finishTurn(token,user,finished));}
    });}catch(RuntimeException rejected){session.cancel();running=false;composer.setText(user);status.setText("تعذّر بدء الرد.");refreshStatus();}
  }
  private void finishTurn(long token,String user,ConversationSession.Turn result){
    if(closed)return;running=false;stopping=false;
    if(token!=epoch){status.setText("انتهى الطلب الملغى؛ لم يُعرض رد قديم.");refreshStatus();return;}
    if(result!=null&&result.status==ConversationSession.Status.DRAFT&&session.isCurrentDraft(result)){
      retry="";reviewedDraft=result;renderHistory();status.setText(result.earlierContextOmitted?"مسودة للمراجعة. اختُصر السياق السابق؛ تحقق من القيود المهمة.":"مسودة محادثة محلية للمراجعة.");
      status.append(" • "+((android.os.SystemClock.elapsedRealtime()-startedAt)/1000)+" ثانية");
    }else{reviewedDraft=null;composer.setText(user);status.setText(result==null?"تعذّر الرد.":explain(result.status));}
    refreshStatus();
  }
  void cancelPending(){
    if(closed||!running||stopping)return;
    composer.setText(retry);stopping=true;epoch++;reviewedDraft=null;session.cancel();if(model instanceof PhoneModel)((PhoneModel)model).stop();
    if(!session.busy()){session.clear();renderHistory();status.setText("أوقفت الطلب ومسحت السياق لتفادي اعتماد رد متأخر.");}
    else status.setText("جارٍ طلب الإيقاف؛ انتظر انتهاء المعالجة فعليًا.");
    refreshStatus();
  }
  private void clearChat(){if(closed)return;invalidatePlanning.run();retry="";if(controller!=null)controller.reset();epoch++;reviewedDraft=null;session.clear();if(model instanceof PhoneModel)((PhoneModel)model).stop();composer.setText("");if(running)stopping=true;renderHistory();status.setText(running?"مُسحت المحادثة. انتظر انتهاء الطلب الملغى.":"مُسحت المحادثة من سياق التطبيق.");refreshStatus();}
  private void reviewPlan(){
    PlanProposal proposal=controller.pending();
    var turn=reviewedDraft;
    if(proposal==null||running||!session.isCurrentDraft(turn))return;
    AlertDialog.Builder dialog=new AlertDialog.Builder(host).setTitle("مراجعة الخطة")
        .setMessage(proposal.preview()+"\n\nتثبيت القيود يبقيها في هذه الجلسة فقط. لحفظ المواعيد اختر التاريخ وراجعها مجددًا.")
        .setNegativeButton("إلغاء",null)
        .setNeutralButton("تثبيت القيود",(a,b)->{
          if(!closed&&session.isCurrentDraft(turn)&&controller.approve(proposal)){
            status.setText("ثُبتت القيود لهذه المحادثة فقط. يمكنك تعديل قيد واحد.");refreshStatus();
          }
        });
    if(!proposal.schedule.slots.isEmpty())dialog.setPositiveButton("تحديد التاريخ",(a,b)->{
      if(!closed&&session.isCurrentDraft(turn))
        ((MainActivity)host).reviewCalendar(proposal,()->{
          if(!closed&&session.isCurrentDraft(turn)&&controller.approve(proposal)){
            status.setText("حُفظت المواعيد المؤكدة في قائمتك.");refreshStatus();
          }
        });
    });
    dialog.show();
  }
  private void reviewDraft(){
    final ConversationSession.Turn draft=reviewedDraft;if(closed||running||draft==null||!session.isCurrentDraft(draft)||manualHandoff==null)return;
    new AlertDialog.Builder(host).setTitle("راجع المسودة قبل التخطيط").setMessage(draft.text+"\n\nلن تُحفظ أو تُفسَّر الرسالة كأوامر. أدخل المهام والمدة والأولوية بنفسك في المخطط اليدوي.").setNegativeButton("رجوع",null).setPositiveButton("فتح المخطط اليدوي",(d,i)->{if(!closed&&!running&&session.isCurrentDraft(draft))manualHandoff.run();}).show();
  }
  void closePanel(){if(closed)return;if(controller!=null)controller.reset();retry="";planning.clear();updatePlanningScope();closed=true;if(checking!=null)checking.cancel();epoch++;reviewedDraft=null;session.clear();if(model instanceof PhoneModel)((PhoneModel)model).stop();composer.setText("");transcript.removeAllViews();worker.shutdown();}
}

