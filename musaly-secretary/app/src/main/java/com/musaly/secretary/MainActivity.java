package com.musaly.secretary;
import android.app.Activity;
import android.os.Bundle;
import android.os.Build;
import android.content.Intent;
import android.content.ActivityNotFoundException;
import android.net.Uri;
import android.provider.Settings;
import android.view.View;
import android.widget.*;
public class MainActivity extends Activity {
  private Button reminderSettings;
  private TextView reminderTimes;
  private EditText entry;
  private LinearLayout items;
  @Override public void onCreate(Bundle state) {
    super.onCreate(state);
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    ScrollView scroll = new ScrollView(this);
    scroll.addView(root);
    scroll.setOnApplyWindowInsetsListener((view, insets) -> {
      view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
              insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
      return insets;
    });
    root.setPadding(24,32,24,24);
    root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
    TextView heading = new TextView(this);
    heading.setText("سكرتير المصلي — نسخة تجريبية");
    heading.setTextSize(23);
    root.addView(heading);
    TextView notice = new TextView(this);
    notice.setText("مهام ومسودات فقط. لا تُدخل بيانات مرضى أو معلومات مالية حساسة.");
    root.addView(notice);
    reminderTimes = new TextView(this);
    reminderTimes.setTextSize(16);
    root.addView(reminderTimes);
    reminderSettings = new Button(this);
    reminderSettings.setOnClickListener(v -> configureReminders());
    root.addView(reminderSettings);
    entry = new EditText(this);
    entry.setId(android.R.id.edit);
    entry.setHint("اكتب المهمة أو المسودة");
    root.addView(entry);
    Button task = new Button(this); task.setText("إضافة مهمة"); root.addView(task);
    task.setOnClickListener(v -> add("مهمة"));
    Button debt = new Button(this); debt.setText("مسودة دين"); root.addView(debt);
    debt.setOnClickListener(v -> add("مسودة دين"));
    items = new LinearLayout(this); items.setOrientation(LinearLayout.VERTICAL);
    root.addView(items);
    setContentView(scroll);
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
    String status = !enabled ? "الإشعارات متوقفة" : exact ? "مفعّلة" : "قد تتأخر التنبيهات";
    reminderTimes.setText("يوميًا بتوقيت عدن  \u200e13:30 • 17:00 • 21:00\u200e\n" + status);
    reminderSettings.setText(!enabled ? "تفعيل الإشعارات" : !exact ? "السماح بالتنبيهات الدقيقة" : "إعدادات الإشعارات");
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
  private void add(String type) {
    String value = entry.getText().toString().trim();
    if(value.isEmpty()) return;
    String old = getPreferences(MODE_PRIVATE).getString("drafts","");
    getPreferences(MODE_PRIVATE).edit().putString("drafts",old+type+": "+value+"\n").apply();
    entry.setText(""); render();
  }
  private void render() {
    items.removeAllViews();
    String data = getPreferences(MODE_PRIVATE).getString("drafts","");
    for(String line : data.split("\n")) {
      if(line.isEmpty()) continue;
      TextView item = new TextView(this); item.setText(line); item.setTextSize(18);
      item.setPadding(0,12,0,12); items.addView(item);
    }
  }
}

