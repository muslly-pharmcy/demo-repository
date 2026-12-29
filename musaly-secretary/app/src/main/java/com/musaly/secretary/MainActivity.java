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
  private Button reminderSettings;
  private TextView count, empty;
  private EditText entry;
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

  @Override public void onCreate(Bundle state) {
    super.onCreate(state);
    ListView list = new ListView(this);
    list.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
    list.setDivider(null);
    list.setBackgroundColor(0xfff3f7f7);
    list.setPadding(dp(16), 0, dp(16), dp(24));
    list.setClipToPadding(false);
    list.setOnApplyWindowInsetsListener((v, i) -> {
      v.setPadding(i.getSystemWindowInsetLeft()+dp(16), i.getSystemWindowInsetTop(),
              i.getSystemWindowInsetRight()+dp(16), i.getSystemWindowInsetBottom()+dp(24));
      return i;
    });
    LinearLayout header = box(false, 0, 0);
    LinearLayout brand = place(header, box(true,0,0),16);
    ImageView logo = new ImageView(this);
    logo.setImageResource(R.drawable.app_icon);
    brand.addView(logo,dp(46),dp(46));
    LinearLayout identity = place(brand,box(false,0,0),10);
    label(identity,"سكرتير المصلي",23,INK,0);
    label(identity,"نسخة تجريبية  •  حفظ محلي",13,GRAY,0);

    LinearLayout schedule = place(header,box(false,NAVY,16),16);
    label(schedule,"تذكيرات يومية  •  بتوقيت عدن",15,0xffaff3df,0);
    LinearLayout times = place(schedule,box(true,0,0),7);
    for (java.time.LocalTime slot : AdenSchedule.TIMES) {
      TextView clock = label(times, slot.toString(),22,PAPER,0);
      clock.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
      clock.setTextDirection(View.TEXT_DIRECTION_LTR);
    }
    reminderSettings = button(schedule,"",0xff15535b,PAPER,10);
    reminderSettings.setOnClickListener(v -> configureReminders());

    LinearLayout editor = place(header,box(false,PAPER,15),14);
    label(editor,"إضافة جديدة",18,INK,0);
    entry = place(editor,new EditText(this),8);
    entry.setId(android.R.id.edit);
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
    count = label(header,"",16,INK,16);
    empty = label(header,"قائمتك فارغة. أضف أول مهمة من الحقل أعلاه.",15,GRAY,8);
    list.addHeaderView(header,null,false);

    String data = getPreferences(MODE_PRIVATE).getString("drafts","");
    for (String line : data.split("\n")) if (!line.isEmpty()) drafts.add(Draft.fromLine(line));
    adapter = new DraftAdapter();
    list.setAdapter(adapter);
    setContentView(list);
    render();
    if (Build.VERSION.SDK_INT >= 33 && !getPreferences(MODE_PRIVATE).getBoolean("asked", false)
            && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != 0) {
      getPreferences(MODE_PRIVATE).edit().putBoolean("asked", true).apply();
      requestNotifications();
    }
  }

  private void requestNotifications() {
    requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 1);
  }

  @Override protected void onResume() {
    super.onResume();
    refreshReminders();
  }

  @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
    super.onRequestPermissionsResult(code, permissions, results);
    if (code == 1) refreshReminders();
  }

  private void refreshReminders() {
    ReminderReceiver.refresh(this);
    boolean enabled = ReminderReceiver.enabled(this);
    boolean exact = ReminderReceiver.exact(this);
    reminderSettings.setText(!enabled ? "الإشعارات متوقفة  •  تفعيل" :
            !exact ? "قد تتأخر التنبيهات  •  تفعيل الدقة" : "التذكيرات مفعّلة  •  الإعدادات");
    reminderSettings.setTextColor(enabled && exact ? 0xffb8f7df : 0xffffdc99);
  }

  private void configureReminders() {
    if (Build.VERSION.SDK_INT >= 33
            && shouldShowRequestPermissionRationale(android.Manifest.permission.POST_NOTIFICATIONS)) {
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

  private void add(boolean debt) {
    String value = Draft.clean(entry.getText().toString());
    if (value.isEmpty()) {
      entry.setError("اكتب وصفًا أولًا");
      return;
    }
    drafts.add(new Draft(debt,value,false));
    entry.setText("");
    getSystemService(InputMethodManager.class).hideSoftInputFromWindow(entry.getWindowToken(),0);
    save();
  }

  private void save() {
    StringBuilder data = new StringBuilder();
    for (Draft d : drafts) data.append(d.line()).append('\n');
    getPreferences(MODE_PRIVATE).edit().putString("drafts",data.toString()).apply();
    render();
  }

  private void render() {
    int tasks = 0, debts = 0;
    for (Draft d : drafts) {
      if (d.debt) debts++;
      else if (!d.done) tasks++;
    }
    count.setText("قائمتي   •   مهام مفتوحة " + tasks + "   |   مسودات " + debts);
    empty.setVisibility(drafts.isEmpty() ? View.VISIBLE : View.GONE);
    adapter.notifyDataSetChanged();
  }

  private void options(Draft d) {
    String[] choices = { "تعديل", "حذف" };
    new AlertDialog.Builder(this).setTitle(d.debt ? "مسودة دين" : "مهمة")
      .setItems(choices,(dialog,index) -> {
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
          drafts.set(drafts.indexOf(d),new Draft(d.debt,value,d.done));
          save();
          edit.dismiss();
        });
      }).show();
  }

  private class DraftAdapter extends BaseAdapter {
    @Override public int getCount() { return drafts.size(); }
    @Override public Draft getItem(int position) { return drafts.get(getCount()-1-position); }
    @Override public long getItemId(int position) { return position; }

    @Override public View getView(int position, View recycled, ViewGroup parent) {
      Draft d = getItem(position);
      Row row = recycled == null ? new Row() : (Row) recycled.getTag();
      row.body.setText(d.text);
      row.body.setTextColor(d.done ? GRAY : INK);
      row.kind.setText(d.debt ? "مسودة دين" : d.done ? "منجزة" : "مهمة");
      row.kind.setTextColor(d.debt ? 0xff874709 : TEAL);
      row.done.setVisibility(d.debt ? View.GONE : View.VISIBLE);
      row.done.setChecked(d.done);
      row.done.setContentDescription((d.done ? "إعادة فتح " : "إنجاز ") + d.text);
      row.done.setOnClickListener(v -> { d.done = row.done.isChecked(); save(); });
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
