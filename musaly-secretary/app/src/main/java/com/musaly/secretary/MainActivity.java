package com.musaly.secretary;

import android.app.Activity;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputFilter;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.util.ArrayList;

public class MainActivity extends Activity {
  private static final int INK = 0xff123740, TEAL = 0xff006e63, GRAY = 0xff46646e,
          MINT = 0xffdcf5ed, PAPER = 0xffffffff, NAVY = 0xff073d47;
  private final ArrayList<Draft> drafts = new ArrayList<>();
  PersonalMemory organizer;
  private Button reminderSettings, reminderToggle;
  private TextView count, empty;
  private EditText entry, taskSearch;
  private Spinner taskFilter;
  private java.util.List<Draft> visibleDrafts = java.util.Collections.emptyList();
  private BaseAdapter adapter;

  private int dp(int value) {
    return Math.round(value * getResources().getDisplayMetrics().density);
  }

  private GradientDrawable shape(int color, int radius) {
    GradientDrawable bg = new GradientDrawable();
    bg.setColor(color);
    bg.setCornerRadius(dp(radius));
    return bg;
  }

  private <T extends View> T place(LinearLayout parent, T child, int gap) {
    boolean row = parent.getOrientation() == LinearLayout.HORIZONTAL;
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(row ? 0 : -1, -2, row ? 1 : 0);
    if (row) lp.setMarginStart(dp(gap)); else lp.topMargin = dp(gap);
    parent.addView(child, lp);
    return child;
  }

  private LinearLayout box(boolean row, int color, int pad) {
    LinearLayout v = new LinearLayout(this);
    v.setOrientation(row ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
    v.setGravity(Gravity.CENTER_VERTICAL);
    v.setPadding(dp(pad), dp(pad), dp(pad), dp(pad));
    if (color != 0) v.setBackground(shape(color, 20));
    return v;
  }

  private TextView label(LinearLayout parent, String text, int size, int color, int gap) {
    TextView v = place(parent, new TextView(this), gap);
    v.setText(text);
    v.setTextSize(size);
    v.setTextColor(color);
    v.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
    if (size >= 17) v.setTypeface(Typeface.DEFAULT_BOLD);
    return v;
  }

  private Button button(LinearLayout parent, String text, int bg, int fg, int gap) {
    Button b = place(parent, new Button(this), gap);
    b.setText(text);
    b.setTextColor(fg);
    b.setTextSize(15);
    b.setMinWidth(0);
    b.setMinimumWidth(0);
    b.setMinHeight(dp(48));
    b.setPadding(dp(6),dp(4),dp(6),dp(4));
    b.setStateListAnimator(null);
    b.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x26007869), shape(bg, 13), null));
    return b;
  }

  private ListView list;
  private LinearLayout home, tasks, schedule;
  private PlannerDashboardView planner;
  private final Button[] tabs = new Button[4];
  private TextView response, status, caption, lastCommand, nextTime, totals;
  private EditText command;
  private Button sound;
  private VoiceOrb orb;
  private ArabicVoice voice;
  private boolean playing, audible;
  private int page;
  private Dictation microphone;

  private TextView centered(LinearLayout parent, String text, int size, int color, int gap) {
    TextView label = label(parent,text,size,color,gap);
    label.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
    return label;
  }

  @Override public void onCreate(Bundle state) {
    super.onCreate(state);
    getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
    audible = getPreferences(MODE_PRIVATE).getBoolean("speakConsentV1",false)
        && getPreferences(MODE_PRIVATE).getBoolean("speak",false);
    organizer=new PersonalMemory(this,drafts);
    microphone = new Dictation(this);
    LinearLayout root = box(false,0,0);
    root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
    root.setBackgroundColor(0xfff2f7f7);
    root.setOnApplyWindowInsetsListener((v,i) -> {
      v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),
          i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());
      return i;
    });
    LinearLayout brand = place(root, box(true,0,0),12);
    brand.setPadding(dp(16),0,dp(16),dp(8));
    ImageView logo = new ImageView(this);
    logo.setImageResource(R.drawable.app_icon);
    brand.addView(logo,dp(44),dp(44));
    LinearLayout name = place(brand,box(false,0,0),9);
    label(name,"المصلي • محلي",20,INK,0);
    label(name,"سكرتيرك الشخصي",12,GRAY,0);
    sound = button(brand,"",MINT,TEAL,4);
    sound.setLayoutParams(new LinearLayout.LayoutParams(dp(92),-2));
    sound.setOnClickListener(v -> {
      if (audible) {
        audible = false;
        getPreferences(MODE_PRIVATE).edit().putBoolean("speak",false).apply();
        voice.stop();
        updateSound();
      } else {
        new AlertDialog.Builder(this).setTitle("تفعيل الرد الصوتي")
          .setMessage("يستخدم الرد خدمة تحويل النص إلى كلام المثبّتة في هاتفك. يختار التطبيق صوتًا لا يتطلب الشبكة بحسب الخدمة. تجنّب بيانات المرضى والمعلومات المالية الحساسة. يمكنك إيقاف الصوت في أي وقت.")
          .setNegativeButton("إلغاء",null).setPositiveButton("تفعيل",(d,i) -> {
            audible = true;
            getPreferences(MODE_PRIVATE).edit().putBoolean("speakConsentV1",true).putBoolean("speak",true).apply();
            updateSound();
            showPage(0);
            answer("تم تشغيل الرد الصوتي.");
          }).show();
      }
    });
    updateSound();

    list = new ListView(this);
    list.setItemsCanFocus(true);
    list.setDivider(null);
    list.setPadding(dp(14),dp(6),dp(14),dp(14));
    list.setClipToPadding(false);
    root.addView(list,new LinearLayout.LayoutParams(-1,0,1));
    LinearLayout nav = place(root,box(true,PAPER,8),0);
    String[] names = {"المساعد","قائمتي","التذكيرات","خطتي"};
    for (int i=0;i<tabs.length;i++) {
      final int target = i;
      tabs[i] = button(nav,names[i],PAPER,GRAY,2);
      tabs[i].setOnClickListener(v -> showPage(target));
    }

    LinearLayout header = box(false,0,0);
    home = place(header,box(false,0,0),0);
    LinearLayout hero = place(home,box(false,NAVY,16),0);
    GradientDrawable ocean = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{0xff102c49,0xff06454e,0xff00665d});
    ocean.setCornerRadius(dp(26));
    hero.setBackground(ocean);
    centered(hero,"كيف أقدر أساعدك؟",22,PAPER,0);
    orb = place(hero,new VoiceOrb(this),4);
    orb.getLayoutParams().height = dp(118);
    caption = centered(hero,"اضغط على الميكروفون وتكلّم",15,0xffb1f8e3,0);
    orb.setOnClickListener(v -> listen());
    caption.setOnClickListener(v -> listen());
    lastCommand = label(hero,"",13,0xffffdc99,8);
    lastCommand.setVisibility(View.GONE);
    response = label(hero,"جرّب أن تقول «أضف مهمة مراجعة المخزون»",15,PAPER,10);
    response.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    status = label(home,"",14,0xff8a4606,6);
    status.setVisibility(View.GONE);

    LinearLayout quick = place(home,box(true,0,0),10);
    button(quick,"ملخّص يومي",MINT,TEAL,0).setOnClickListener(v -> runCommand("ملخص اليوم"));
    button(quick,"اقرأ مهامي",0xffffedce,0xff764004,7).setOnClickListener(v -> runCommand("اقرأ مهامي"));
    LinearLayout input = place(home,box(true,PAPER,7),10);
    command = place(input,new EditText(this),0);
    command.setId(android.R.id.input);
    command.setSaveEnabled(false);
    command.setHint("اسأل السكرتير أو أضف مهمة");
    command.setTextColor(INK);
    command.setHintTextColor(GRAY);
    command.setTextSize(16);
    command.setSingleLine();
    command.setFilters(new InputFilter[]{new InputFilter.LengthFilter(500)});
    command.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEND);
    command.setOnEditorActionListener((v,id,key) -> { submit(); return true; });
    Button send = button(input,"إرسال",TEAL,PAPER,4);
    send.setLayoutParams(new LinearLayout.LayoutParams(dp(72),-2));
    send.setOnClickListener(v -> submit());
    totals = label(home,"",15,INK,12);
    totals.setOnClickListener(v -> showPage(1));
    Button next = button(home,"",PAPER,TEAL,8);
    nextTime = next;
    next.setOnClickListener(v -> showPage(2));
    button(home,"محادثة دون إنترنت",TEAL,PAPER,10).setOnClickListener(v->showPage(3));
    button(home,"أمثلة الأوامر وإعدادات الصوت",0xffe3eeee,INK,10)
        .setOnClickListener(v -> help());

    schedule = place(header,box(false,NAVY,16),0);
    label(schedule,"تذكيرات يومية  •  بتوقيت عدن",18,0xffaff3df,0);
    LinearLayout times = place(schedule,box(true,0,0),12);
    times.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
    for (java.time.LocalTime slot : AdenSchedule.TIMES) {
      TextView clock = centered(times,slot.toString(),21,PAPER,0);
      clock.setTextDirection(View.TEXT_DIRECTION_LTR);
    }
    reminderSettings = button(schedule,"",0xff15535b,PAPER,14);
    reminderSettings.setOnClickListener(v -> configureReminders());
    reminderToggle = button(schedule,"",MINT,TEAL,8);
    reminderToggle.setOnClickListener(v -> {
      ReminderReceiver.setRequested(this,!ReminderReceiver.requested(this));
      refreshReminders();
    });
    button(schedule,"مراجعة اليوم واقتراح الغد",MINT,TEAL,8).setOnClickListener(v->daily(2));
    label(schedule,"تنبيه عام لمراجعة القائمة في كل موعد. كتابة وقت داخل مهمة لا تنشئ منبّهًا خاصًا بها.",15,PAPER,14);
    label(schedule,"إذا كانت النسخة القديمة مثبّتة، أوقف إشعاراتها لتجنّب التكرار.",14,0xffaff3df,12);

    tasks = place(header,box(false,0,0),0);
    LinearLayout editor = place(tasks,box(false,PAPER,15),0);
    label(editor,"إضافة جديدة",18,INK,0);
    entry = place(editor,new EditText(this),8);
    entry.setId(android.R.id.edit);entry.setSaveEnabled(false);
    entry.setHint("اكتب مهمة أو مسودة دين");
    entry.setTextSize(16);
    entry.setTextColor(INK);
    entry.setHintTextColor(GRAY);
    entry.setBackground(shape(0xffeff5f5,12));
    entry.setPadding(dp(12),dp(12),dp(12),dp(12));
    entry.setSingleLine();
    entry.setFilters(new InputFilter[]{new InputFilter.LengthFilter(500)});
    entry.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
    entry.setOnEditorActionListener((v,id,event) -> { add(false); return true; });
    LinearLayout actions = place(editor,box(true,0,0),10);
    button(actions,"إضافة مهمة",TEAL,PAPER,0).setOnClickListener(v -> add(false));
    button(actions,"مسودة دين",0xffffefd6,0xff774308,8).setOnClickListener(v -> add(true));
    label(editor,"تجنّب بيانات المرضى والمعلومات المالية الحساسة.",13,GRAY,8);
    button(editor,"معاينة وتصدير الذاكرة",MINT,TEAL,6).setOnClickListener(v->organizer.preview());
    count = label(tasks,"",16,INK,16);
    taskSearch = place(tasks,new EditText(this),8);
    taskSearch.setSaveEnabled(false);
    taskSearch.setHint("بحث في قائمتك");
    taskSearch.setContentDescription("بحث في قائمتك");
    taskSearch.setSingleLine();
    taskSearch.setTextColor(INK);
    taskSearch.setHintTextColor(GRAY);
    taskSearch.setFilters(new InputFilter[]{new InputFilter.LengthFilter(200)});
    taskFilter = place(tasks,new Spinner(this),8);
    taskFilter.setContentDescription("تصفية القائمة");
    ArrayAdapter<String> filters = new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,
        new String[]{"كل العناصر","مهام مفتوحة","مهام منجزة","مسودات دين"});
    filters.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
    taskFilter.setAdapter(filters);
    taskSearch.addTextChangedListener(new android.text.TextWatcher() {
      public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
      public void onTextChanged(CharSequence s,int start,int before,int count) { if (adapter!=null) render(); }
      public void afterTextChanged(android.text.Editable e) {}
    });
    taskFilter.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
      public void onItemSelected(AdapterView<?> parent,View view,int position,long id) { if (adapter!=null) render(); }
      public void onNothingSelected(AdapterView<?> parent) {}
    });
    empty = label(tasks,"قائمتك فارغة. أضف أول مهمة من الحقل أعلاه.",15,GRAY,8);
    planner=place(header,new PlannerDashboardView(this),0);
    list.addHeaderView(header,null,false);

    android.content.SharedPreferences store = getSharedPreferences(Agenda.STORE,MODE_PRIVATE);
    drafts.addAll(Agenda.read(store.getString(Agenda.KEY,null),getPreferences(MODE_PRIVATE).getString("drafts","")));
    if (!store.contains(Agenda.KEY)) {
      if (store.edit().putString(Agenda.KEY,Agenda.encode(drafts)).commit())
        getPreferences(MODE_PRIVATE).edit().remove("drafts").apply();
    }
    adapter = new DraftAdapter();
    list.setAdapter(adapter);
    voice = new ArabicVoice(this,(active,error) -> {
      playing = active;
      orb.playing(active);
      caption.setText(active ? "اضغط لإيقاف الصوت" : "اضغط على الميكروفون وتكلّم");
      if (error != null) issue(error);
    });
    setContentView(root);
    showPage(state == null ? 3 : state.getInt("tab",3));
    if(state==null)openReview(getIntent());
    if (state != null) {
      command.setText(state.getString("command",""));
      entry.setText(state.getString("entry",""));
      response.setText(state.getString("reply",response.getText().toString()));
      taskSearch.setText(state.getString("taskSearch",""));
      taskFilter.setSelection(Math.max(0,Math.min(3,state.getInt("taskFilter",0))));
    }
  }

  @Override protected void onSaveInstanceState(Bundle state) {
    state.putInt("tab",page);


    state.putInt("taskFilter",taskFilter.getSelectedItemPosition());



    super.onSaveInstanceState(state);
  }

  @Override protected void onNewIntent(Intent intent){
    super.onNewIntent(intent);
    openReview(intent);
  }
  private void openReview(Intent intent){
    int slot=intent.getIntExtra("reviewSlot",-1);
    if(slot>=0&&slot<3)daily(slot);
  }
  private void daily(int slot){
    if(getSystemService(android.app.KeyguardManager.class).isDeviceLocked())return;
    var now=java.time.Instant.now();
    var items=Agenda.review(drafts,slot,now);
    var names=new String[items.size()];
    for(int i=0;i<items.size();i++){
      Draft d=items.get(i);
      names[i]=(d.debt?"متابعة مسودة":d.text)+(d.due==null?"":" • "+Agenda.FORMAT.format(d.due));
    }
    String title=slot==2?"اقتراح الغد • اختر لتحديد الموعد بنفسك":slot==1?"المنجز والمتأخر":"مواعيد اليوم والمتأخرات والمسودات";
    new AlertDialog.Builder(this).setTitle(title+"\n"+Agenda.digest(drafts,slot,now))
        .setItems(names,(dialog,i)->{
          Draft d=items.get(i);
          if(d.debt)followUp(d);else if(slot==2)timing(d);else options(d);
        }).setNegativeButton("إغلاق",null).show();
  }

  private void updateSound() {
    sound.setText(audible ? "كتم الرد" : "تفعيل الرد");
  }

  private void showPage(int target) {
    if (playing) voice.stop();
    hideKeyboard();
    if(page==3&&target!=3&&planner!=null)planner.pauseChat();
    page = target;
    home.setVisibility(page==0 ? View.VISIBLE : View.GONE);
    tasks.setVisibility(page==1 ? View.VISIBLE : View.GONE);
    schedule.setVisibility(page==2 ? View.VISIBLE : View.GONE);
    planner.setVisibility(page==3 ? View.VISIBLE : View.GONE);
    for(int i=0;i<tabs.length;i++) {
      tabs[i].setSelected(i==page);
      tabs[i].setTextColor(i==page ? PAPER : GRAY);
      tabs[i].setBackground(shape(i==page ? TEAL : PAPER,14));
    }
    render();
    list.setSelection(0);
    if (page==2) refreshReminders();
  }

  private void issue(String message) {
    status.setText(message);
    status.setVisibility(View.VISIBLE);
    list.setSelection(0);
  }

  private void help() {
    new AlertDialog.Builder(this).setTitle("الأوامر الصوتية والكتابية")
        .setMessage("• أضف مهمة مراجعة الطلبات\n• مسودة دين للمراجعة\n• إيش باقي عليّ؟\n• اقرأ مهامي\n• متى التذكير القادم؟\n\nيعتمد الصوت على خدمات هاتفك. يتطلب الإملاء تعرّفًا على الجهاز والنطق صوتًا عربيًا مثبّتًا. تجنّب ذكر بيانات حساسة.\n\nلضبط النطق اختر صوتًا عربيًا من إعدادات تحويل النص إلى كلام.")
        .setPositiveButton("تم",null).setNeutralButton("ضبط النطق",(d,i) -> {
          try { startActivity(new Intent("com.android.settings.TTS_SETTINGS")); }
          catch (ActivityNotFoundException | SecurityException missing) { issue("ابحث في إعدادات الهاتف عن تحويل النص إلى كلام."); }
        }).show();
  }

  private void listen() {
    if (playing) { voice.stop(); return; }
    dictate(this::runCommand);
  }

  void dictate(java.util.function.Consumer<String> target) {
    voice.stop();
    microphone.start(target);
  }

  void readOrStop(String message) {
    if (playing) { voice.stop(); return; }
    new AlertDialog.Builder(this).setTitle("قراءة الرد بصوت مسموع؟")
      .setMessage("تأكد من خصوصية المكان. سيُرسل النص إلى صوت عربي مثبّت على الهاتف.")
      .setNegativeButton("إلغاء",null).setPositiveButton("اقرأ",(d,i)->voice.speak(message)).show();
  }

  private boolean contactPickPending=false;
  void selectPhoneContact(){
    if(!contactPickPending&&!isFinishing()&&!isDestroyed())contactPickPending=PhoneContactHandoff.start(this);
  }

  @Override protected void onActivityResult(int request,int result,Intent intent) {
    super.onActivityResult(request,result,intent);
    if(request==PhoneContactHandoff.PICK){
      boolean pending=contactPickPending;contactPickPending=false;
      PhoneContactHandoff.result(this,request,result,intent,pending);return;
    }
    if(request==PersonalMemory.EXPORT){organizer.finishExport(result==RESULT_OK&&intent!=null?intent.getData():null);return;}
    if (request==ConversationPanelView.PICK && planner!=null) planner.modelResult(result,intent);
  }

  private void hideKeyboard() {
    getSystemService(InputMethodManager.class).hideSoftInputFromWindow(list.getWindowToken(),0);
    list.clearFocus();
  }

  private void submit() {
    String text = command.getText().toString().trim();
    if (text.isEmpty()) { command.setError("اكتب أمرًا أولًا"); return; }
    hideKeyboard();
    command.setText("");
    runCommand(text);
  }

  private void answer(String message) {
    status.setVisibility(View.GONE);
    response.setText(message);
    list.setSelection(0);
    if (audible) voice.speak(message);
  }

  private void runCommand(String text) {
    voice.stop();
    UnifiedRequestRouter.Decision decision=UnifiedConversationController.route(text);
    if(decision.kind==UnifiedRequestRouter.Kind.INVALID){issue(decision.message);return;}
    if(decision.kind==UnifiedRequestRouter.Kind.CHAT){showPage(3);planner.acceptConversation(text);return;}
    lastCommand.setText(getString(R.string.last_command, text));
    lastCommand.setVisibility(View.VISIBLE);
    Assistant a = decision.local;
    switch(a.action) {
      case SUMMARY: response.setText(Assistant.summary(drafts,false)); status.setVisibility(View.GONE); break;
      case READ:
        String items=Assistant.summary(drafts,true);
        response.setText(items); status.setVisibility(View.GONE);
        if (audible) readOrStop(items);
        break;
      case NEXT: answer(reminderText()); break;
      case HELP: answer("أقدر ألخّص مهامك وأقرأها وأعرض موعد التذكير. لإضافة مهمة قل أضف مهمة ثم اذكر التفاصيل."); break;
      case TASK: case DEBT:
        review(a.body,a.action==Assistant.Action.DEBT);
        break;
      default:
        showPage(3);planner.acceptConversation(text);
    }
  }

  /** Only called for an explicitly typed/spoken local command; never for model output. */
  String localCommandFromConversation(Assistant a) {
    switch(a.action) {
      case SUMMARY: return Assistant.summary(drafts,false);
      case READ: { String items=Assistant.summary(drafts,true); if(audible)readOrStop(items); return items; }
      case NEXT: return reminderText();
      case HELP: return "يمكنني مراجعة مهامك وإضافة مسودات بموافقتك، أو مناقشة خطة إذا كان النموذج المحلي جاهزًا.";
      case TASK: case DEBT: review(a.body,a.action==Assistant.Action.DEBT); return "راجع نافذة المسودة. لم يُحفظ شيء بعد.";
      default: return "هذا طلب للمحادثة وليس أمر تنفيذ محليًا.";
    }
  }

  void reviewCalendar(PlanProposal proposal,Runnable success){
    EditText field=new EditText(this);
    field.setHint("YYYY-MM-DD");
    field.setSingleLine();
    AlertDialog dialog=new AlertDialog.Builder(this).setTitle("تاريخ الخطة بتوقيت عدن")
      .setView(field).setNegativeButton("إلغاء",null).setPositiveButton("معاينة",null).show();
    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
      java.time.LocalDate day;
      try{
        day=java.time.LocalDate.parse(ManualPlanInput.digits(field.getText().toString()));
        proposal.additions(day,drafts);
      }catch(java.time.DateTimeException bad){field.setError("حدد تاريخًا صحيحًا");return;}
      catch(IllegalArgumentException conflict){field.setError("يوجد تداخل مع موعد محفوظ");return;}
      dialog.dismiss();
      new AlertDialog.Builder(this).setTitle("حفظ المواعيد في "+day+"؟")
        .setMessage(proposal.preview()+"\nستُحفظ المواعيد المدرجة فقط، بلا إرسال أو تنبيه فردي.")
        .setNegativeButton("إلغاء",null).setPositiveButton("تأكيد الحفظ",(a,b)->{
          try{
            var additions=proposal.additions(day,drafts);
            var all=new ArrayList<>(drafts);
            all.addAll(additions);
            if(!getSharedPreferences(Agenda.STORE,MODE_PRIVATE).edit().putString(Agenda.KEY,Agenda.encode(all)).commit()){
              Toast.makeText(this,"تعذر تأكيد الحفظ، تحقق من المساحة.",Toast.LENGTH_LONG).show();return;
            }
            drafts.addAll(additions);render();success.run();
          }catch(IllegalArgumentException conflict){Toast.makeText(this,"تعارض في المواعيد",Toast.LENGTH_LONG).show();}
        }).show();
    });
  }

  private void review(String text, boolean debt) {
    EditText field = new EditText(this);
    field.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
    field.setSingleLine();
    field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(500)});
    field.setText(text);
    field.setSelection(field.length());
    field.setHint("اكتب التفاصيل");
    String prompt = "راجع النص قبل الحفظ. لا يوجد تنبيه خاص بهذا العنصر.";
    answer(prompt);
    AlertDialog dialog = new AlertDialog.Builder(this).setTitle(debt ? "مراجعة مسودة دين" : "مراجعة المهمة")
        .setMessage(prompt).setView(field).setNegativeButton("إلغاء",null)
        .setPositiveButton("حفظ",null).show();
    dialog.setOnDismissListener(d -> {
      if (prompt.contentEquals(response.getText())) {
        voice.stop();
        response.setText("لم يُحفظ أي تغيير.");
      }
    });
    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
      String value = Draft.clean(field.getText().toString());
      if (value.isEmpty()) { field.setError("أدخل التفاصيل"); return; }
      if(duplicate(debt,value)){field.setError("موجودة مسبقًا");return;}
      Draft candidate=new Draft(debt,value,false);
      ArrayList<Draft> all=new ArrayList<>(drafts);
      all.add(candidate);
      if(!getSharedPreferences(Agenda.STORE,MODE_PRIVATE).edit().putString(Agenda.KEY,Agenda.encode(all)).commit()){
        field.setError("لم يتأكد الحفظ. تحقق من المساحة.");return;
      }
      drafts.add(candidate);render();
      if(page==1)entry.setText("");
      Toast.makeText(this,debt?"حُفظت مسودة فقط":"حُفظت المهمة",Toast.LENGTH_SHORT).show();
      answer(debt ? "حفظت المسودة في قائمتك." : "أضفت المهمة إلى قائمتك.");
      dialog.dismiss();
    });
  }

  private String reminderText() {
    if (!ReminderReceiver.requested(this)) return "التذكيرات متوقفة في التطبيق. استأنفها من التذكيرات.";
    if (!ReminderReceiver.enabled(this)) return "الإشعارات متوقفة. فعّلها من التذكيرات.";
    return "التذكير القادم " + Assistant.next(java.time.Instant.now())
        + (ReminderReceiver.exact(this) ? "." : " وقد يتأخر.");
  }

  @Override protected void onPause() { microphone.pause(); if (voice!=null) voice.stop(); if(planner!=null)planner.pauseChat(); super.onPause(); }
  @Override protected void onDestroy() { microphone.cancel(); if(planner!=null)planner.closeChat(); voice.close(); super.onDestroy(); }

  private void requestNotifications() {
    if (Build.VERSION.SDK_INT >= 33) {
      requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 1);
    }
  }

  @Override protected void onResume() {
    super.onResume();
    if(planner!=null)planner.refreshChat();
    refreshReminders();
  }

  @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
    super.onRequestPermissionsResult(code, permissions, results);
    if (code == 1) refreshReminders();
    if (code == 42) microphone.permission(results.length>0 && results[0]==0);
  }

  private void refreshReminders() {
    ReminderReceiver.refresh(this);
    nextTime.setText(reminderText());
    boolean enabled = ReminderReceiver.enabled(this);
    boolean exact = ReminderReceiver.exact(this);
    boolean requested = ReminderReceiver.requested(this);
    reminderSettings.setText(!requested ? "التذكيرات متوقفة في التطبيق" :
            !enabled ? "الإشعارات متوقفة  •  تفعيل" :
            !exact ? "قد تتأخر التنبيهات  •  تفعيل الدقة" : "التذكيرات مفعّلة  •  الإعدادات");
    reminderSettings.setEnabled(requested);
    reminderToggle.setText(requested ? "إيقاف التذكيرات مؤقتًا" : "استئناف التذكيرات");
    reminderSettings.setTextColor(enabled && exact ? 0xffb8f7df : 0xffffdc99);
  }

  private void configureReminders() {
    if (Build.VERSION.SDK_INT >= 33
            && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
            && (!getPreferences(MODE_PRIVATE).getBoolean("asked",false)
                || shouldShowRequestPermissionRationale(android.Manifest.permission.POST_NOTIFICATIONS))) {
      getPreferences(MODE_PRIVATE).edit().putBoolean("asked",true).apply();
      requestNotifications();
      return;
    }
    Uri app = Uri.parse("package:" + getPackageName());
    Intent settings = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
    if (Build.VERSION.SDK_INT >= 31 && ReminderReceiver.enabled(this) && !ReminderReceiver.exact(this)) {
      settings = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, app);
    }
    try {
      startActivity(settings);
    } catch (ActivityNotFoundException missing) {
      startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app));
    }
  }

  private boolean duplicate(boolean debt,String text){
    for(Draft d:drafts)if(d.debt==debt&&d.text.equals(text)&&!d.done&&!d.recorded&&d.due==null)return true;
    return false;
  }

  private void add(boolean debt) {
    String value = Draft.clean(entry.getText().toString());
    if (value.isEmpty()) {
      entry.setError("اكتب وصفًا أولًا");
      return;
    }
    if(debt){review(value,true);return;}
    if(duplicate(debt,value)){entry.setError("موجودة مسبقًا");return;}
    drafts.add(new Draft(debt,value,false));
    entry.setText("");
    getSystemService(InputMethodManager.class).hideSoftInputFromWindow(entry.getWindowToken(),0);
    save();
  }

  private void persistAgenda() {
    getSharedPreferences(Agenda.STORE,MODE_PRIVATE).edit().putString(Agenda.KEY,Agenda.encode(drafts)).apply();
  }

  private void save() {
    persistAgenda();
    render();
  }

  private void render() {
    int open = 0, done = 0, debts = 0;
    for (Draft d : drafts) {
      if (d.debt) debts++;
      else if (d.done) done++;
      else open++;
    }
    totals.setText(getString(R.string.task_totals, open, done, debts));
    count.setText(getString(R.string.task_list_totals, open, done, debts));
    visibleDrafts = DraftQuery.select(drafts,taskFilter.getSelectedItemPosition(),taskSearch.getText().toString());
    empty.setText(drafts.isEmpty() ? "قائمتك فارغة. أضف أول مهمة من الحقل أعلاه." :
        "لا توجد عناصر مطابقة للبحث أو التصفية.");
    empty.setVisibility(visibleDrafts.isEmpty() ? View.VISIBLE : View.GONE);
    adapter.notifyDataSetChanged();
  }

  private void followUp(Draft d) {
    String question = "يا محمد، هل سجلت هذه المسودة أم لا؟";
    new AlertDialog.Builder(this).setTitle(question)
        .setMessage(d.text+"\nتغيير المتابعة فقط، بلا قيد مالي.")
        .setPositiveButton("سجلتها",(a,b)->{ d.recorded=true; save(); })
        .setNegativeButton("ما زالت",(a,b)->{ d.recorded=false; save(); })
        .setNeutralButton("إلغاء",null).setOnDismissListener(a->voice.stop()).show();

  }

  private void timing(Draft d) {
    LinearLayout form = box(false,0,16);
    EditText date = place(form,new EditText(this),4);
    date.setHint("2026-12-31 13:30");
    date.setSingleLine();
    date.setText(d.due==null ? "" : Agenda.FORMAT.format(d.due));
    EditText length = place(form,new EditText(this),4);
    length.setHint("مدة الموعد بالدقائق (اختياري)");
    length.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
    if (d.duration>0) length.setText(String.valueOf(d.duration));
    CheckBox urgent = place(form,new CheckBox(this),4);
    urgent.setText("عاجل"); urgent.setChecked(d.urgent);
    AlertDialog editor = new AlertDialog.Builder(this).setTitle("الاستحقاق بتوقيت عدن")
        .setMessage("أدخل التاريخ والوقت أو اتركهما فارغين. بإضافة مدة يصبح الوقت بداية موعد. التنبيهات ضمن المراجعات اليومية.")
        .setView(form).setNegativeButton("إلغاء",null).setPositiveButton("تأكيد",null).show();
    editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
      java.time.Instant at;
      try { at=Agenda.parse(date.getText().toString()); }
      catch (java.time.DateTimeException e) { date.setError("اكتب التاريخ والوقت مثل 2026-12-31 13:30"); return; }
      int minutes;
      try { minutes=length.length()==0 ? 0 : Integer.parseInt(length.getText().toString()); }
      catch (NumberFormatException e) { minutes=-1; }
      if (minutes<0 || minutes>1440 || (minutes>0 && at==null)) {
        length.setError("تحتاج المدة إلى موعد محدد وبحد أقصى ١٤٤٠ دقيقة"); return;
      }
      if (Agenda.conflict(drafts,d,at,minutes)) { date.setError("يتداخل مع موعد قائم"); return; }
      d.due=at; d.duration=minutes; d.urgent=urgent.isChecked(); save(); editor.dismiss();
    });
  }

  private void options(Draft d) {
    String[] choices = d.debt ? new String[]{"تعديل","حذف","متابعة التسجيل"} :
        new String[]{"تعديل","حذف","الموعد والأولوية","المشروع"};
    new AlertDialog.Builder(this).setTitle(d.debt ? "مسودة دين" : "مهمة")
      .setItems(choices,(dialog,index) -> {
        if (index == 3) { organizer.project(d,this::save);return; }
        if (index == 2) { if (d.debt) followUp(d); else timing(d); return; }
        if (index == 1) {
          new AlertDialog.Builder(this).setTitle("حذف هذا العنصر؟")
            .setMessage(d.text).setNegativeButton("إلغاء",null)
            .setPositiveButton("حذف",(a,b) -> { drafts.remove(d); save(); }).show();
          return;
        }
        EditText field = new EditText(this);
        field.setSingleLine();
        field.setText(d.text);
        field.setSelection(d.text.length());
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(Math.max(500,d.text.length()))});
        AlertDialog edit = new AlertDialog.Builder(this).setTitle("تعديل")
            .setView(field).setNegativeButton("إلغاء",null).setPositiveButton("حفظ",null).show();
        edit.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
          String value = Draft.clean(field.getText().toString());
          if (value.isEmpty()) { field.setError("اكتب وصفًا"); return; }
          d.text = value;
          save();
          edit.dismiss();
        });
      }).show();
  }

  private class DraftAdapter extends BaseAdapter {
    @Override public int getCount() { return page==1 ? visibleDrafts.size() : 0; }
    @Override public Draft getItem(int position) { return visibleDrafts.get(position); }
    @Override public long getItemId(int position) { return position; }

    @Override public View getView(int position, View recycled, ViewGroup parent) {
      Draft d = getItem(position);
      Row row = recycled == null ? new Row() : (Row) recycled.getTag();
      row.body.setText(d.text + (d.urgent ? " • عاجل" : "")
          + (d.debt?"":" • "+d.worker+(d.project.isEmpty()?"":" • "+d.project))
          + (d.due==null ? "" : "\n"+Agenda.FORMAT.format(d.due)+(d.duration==0 ? "" : " • "+d.duration+" دقيقة"))
          + (d.completed==null ? "" : "\nتم الإنجاز "+Agenda.FORMAT.format(d.completed)));
      row.body.setTextColor(d.done ? GRAY : INK);
      row.kind.setText(d.debt ? (d.recorded ? "تمت متابعتها" : "مسودة دين") : d.done ? "منجزة" : "مهمة");
      row.kind.setTextColor(d.debt ? 0xff874709 : TEAL);
      row.done.setVisibility(d.debt ? View.GONE : View.VISIBLE);
      row.done.setChecked(d.done);
      row.done.setContentDescription((d.done ? "إعادة فتح " : "إنجاز ") + d.text);
      row.done.setOnClickListener(v -> { if (!d.debt) {
        d.done = row.done.isChecked();
        if (Agenda.conflict(drafts,d,d.due,d.duration)) {
          d.done=true; row.done.setChecked(true);
          Toast.makeText(MainActivity.this,"عدّل الموعد المتداخل قبل إعادة الفتح",Toast.LENGTH_LONG).show();
          return;
        }
        d.completed=d.done ? java.time.Instant.now() : null;
        save();
      } });
      row.menu.setContentDescription("خيارات " + d.text);
      row.menu.setOnClickListener(v -> options(d));
      return row.root;
    }
  }

  private class Row {
    final LinearLayout root = box(false,0,0);
    final CheckBox done = new CheckBox(MainActivity.this);
    final TextView kind, body;
    final Button menu;
    Row() {
      root.setTag(this);
      LinearLayout row = place(root,box(true,PAPER,10),10);
      row.addView(done,dp(48),dp(48));
      LinearLayout text = place(row,box(false,0,0),4);
      kind = label(text,"",13,TEAL,0);
      body = label(text,"",16,INK,0);
      menu = button(row,"•••",MINT,TEAL,8);
      LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) menu.getLayoutParams();
      lp.width = dp(48);
      lp.weight = 0;
    }
  }
}

