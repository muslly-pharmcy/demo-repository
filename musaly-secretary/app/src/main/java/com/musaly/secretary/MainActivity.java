package com.musaly.secretary;
import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.*;
public class MainActivity extends Activity {
  private EditText entry;
  private LinearLayout items;
  @Override public void onCreate(Bundle state) {
    super.onCreate(state);
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(24,32,24,24);
    root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
    TextView heading = new TextView(this);
    heading.setText("سكرتير المصلي — نسخة تجريبية");
    heading.setTextSize(23);
    root.addView(heading);
    TextView notice = new TextView(this);
    notice.setText("مهام ومسودات فقط. لا تُدخل بيانات مرضى أو معلومات مالية حساسة.");
    root.addView(notice);
    entry = new EditText(this);
    entry.setHint("اكتب المهمة أو المسودة");
    root.addView(entry);
    Button task = new Button(this); task.setText("إضافة مهمة"); root.addView(task);
    task.setOnClickListener(v -> add("مهمة"));
    Button debt = new Button(this); debt.setText("مسودة دين"); root.addView(debt);
    debt.setOnClickListener(v -> add("مسودة دين"));
    items = new LinearLayout(this); items.setOrientation(LinearLayout.VERTICAL);
    ScrollView scroll = new ScrollView(this); scroll.addView(items); root.addView(scroll);
    setContentView(root); render();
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
