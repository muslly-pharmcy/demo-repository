package com.musaly.secretary;
import java.util.*;
/** Pure, temporary manual-planning entry validation. No model or storage. */
final class ManualPlanInput {
 static final String WORKER="أنا";
 enum Priority { LOW, NORMAL, HIGH }
 static final class Entry {
  final String id,title; final int minutes; final Priority priority; final boolean required;
  Entry(String id,String title,String duration,Priority priority,boolean required){
   if(id==null||id.trim().isEmpty()||title==null||title.trim().isEmpty()||title.trim().length()>200||priority==null)
    throw new IllegalArgumentException("اكتب عنوانًا واضحًا لا يتجاوز ٢٠٠ حرف");
   this.id=id;this.title=title.trim();this.minutes=duration(duration);this.priority=priority;this.required=required;
  }
 }
 private static String digits(String text){
  if(text==null)throw new IllegalArgumentException("أدخل قيمة صحيحة");
  StringBuilder out=new StringBuilder();
  for(char c:text.trim().toCharArray()){
   if(c>='٠'&&c<='٩')c=(char)('0'+c-'٠');
   else if(c>='۰'&&c<='۹')c=(char)('0'+c-'۰');
   out.append(c);
  }
  return out.toString();
 }
 static int duration(String raw){
  String s=digits(raw);if(!s.matches("[0-9]{1,4}"))throw new IllegalArgumentException("حدد المدة بالدقائق");
  int n=Integer.parseInt(s);if(n<1||n>1440)throw new IllegalArgumentException("المدة من ١ إلى ١٤٤٠ دقيقة");return n;
 }
 static int minute(String raw,boolean end){
  String s=digits(raw);if(!s.matches("[0-9]{2}:[0-9]{2}"))throw new IllegalArgumentException("اكتب الوقت بصيغة 09:30");
  int h=Integer.parseInt(s.substring(0,2)), m=Integer.parseInt(s.substring(3));
  if(m>59||h>23&&!(end&&h==24&&m==0))throw new IllegalArgumentException("وقت غير صالح");
  return h*60+m;
 }
 static String time(int n){return String.format(Locale.ROOT,"%02d:%02d",n/60,n%60);}
 static ConstraintPlanner.Plan propose(List<Entry> entries,String from,String to){
  if(entries==null||entries.isEmpty()||entries.size()>ConstraintPlanner.MAX_TASKS)
   throw new IllegalArgumentException("أضف من مهمة واحدة إلى ٦٤ مهمة");
  int start=minute(from,false),end=minute(to,true);
  if(start>=end)throw new IllegalArgumentException("حدد فترة عمل في يوم واحد، والنهاية بعد البداية");
  List<ConstraintPlanner.Task> tasks=new ArrayList<>();
  for(Entry e:entries){
   int priority=e.priority==Priority.HIGH?90:e.priority==Priority.LOW?10:50;
   tasks.add(new ConstraintPlanner.Task(e.id,e.title,WORKER,e.title.toLowerCase(Locale.ROOT),e.minutes,priority,start,e.required,null));
  }
  return ConstraintPlanner.propose(tasks,Collections.singletonList(new ConstraintPlanner.Window(WORKER,start,end)));
 }
}
