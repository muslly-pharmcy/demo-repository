package com.musaly.secretary;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.text.InputFilter;
import android.widget.*;
import org.json.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;

/** Private organizer. Only snapshot(), never the export or project fields, can enter model input. */
final class PersonalMemory {
    static final int EXPORT=6842;
    static final String NOTE="assistantNoteV1";
    private static final String PREFIX="project.v1.";
    private final Activity host;
    private final SharedPreferences local;
    private final List<Draft> agenda;
    private String export;
    PersonalMemory(Activity host,List<Draft> agenda){
        this.host=host;this.agenda=agenda;local=host.getPreferences(Context.MODE_PRIVATE);
    }
    record Note(String id,String content,long edited){}
    record Snapshot(String noteId,String content){}
    record Project(String name,String goal,String decision,String obstacle){}
    record Reminder(LocalTime time,ZoneId zone,String repeat,boolean requested,boolean enabled){}
    private Note note(){
        return new Note(NOTE,local.getString(NOTE,""),local.getLong("noteEdited",0L));
    }
    Snapshot snapshot(){
        Note n=note();
        return new Snapshot(n.id(),n.content());
    }
    boolean saveNote(String content){
        if(content.length()>240)return false;
        var edit=local.edit();
        if(content.isEmpty())edit.remove(NOTE).remove("noteEdited");
        else edit.putString(NOTE,content).putLong("noteEdited",System.currentTimeMillis());
        return edit.commit();
    }
    private Project get(String name)throws JSONException{
        var o=new JSONObject(local.getString(PREFIX+name,"{}"));
        return new Project(name,o.optString("goal"),o.optString("decision"),o.optString("obstacle"));
    }
    private JSONObject json(Project p)throws JSONException{
        return new JSONObject().put("name",p.name()).put("goal",p.goal()).put("decision",p.decision()).put("obstacle",p.obstacle());
    }
    private EditText field(LinearLayout box,String hint,String value){
        EditText e=new EditText(host);e.setHint(hint);e.setText(value);e.setSaveEnabled(false);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(180)});box.addView(e);return e;
    }
    private void tell(String s){Toast.makeText(host,s,Toast.LENGTH_LONG).show();}
    void project(Draft task,Runnable refresh){
        var box=new LinearLayout(host);box.setOrientation(LinearLayout.VERTICAL);
        var name=field(box,"اسم المشروع",task.project);
        new AlertDialog.Builder(host).setTitle("مشروع المهمة").setView(box)
            .setNegativeButton("إلغاء",null).setNeutralButton("فصل المهمة",(a,b)->{task.project="";refresh.run();})
            .setPositiveButton("عرض",(a,b)->{
                String key=Draft.clean(name.getText().toString());
                if(key.isEmpty()){tell("اكتب اسم المشروع");return;}
                try{editProject(task,get(key),refresh);}catch(JSONException e){tell("تعذرت قراءة المشروع. لم يتغير.");}
            }).show();
    }
    private void editProject(Draft task,Project p,Runnable refresh){
        var box=new LinearLayout(host);box.setOrientation(LinearLayout.VERTICAL);
        var goal=field(box,"الهدف",p.goal());
        var decision=field(box,"آخر قرار",p.decision());
        var obstacle=field(box,"العوائق",p.obstacle());
        StringBuilder members=new StringBuilder("لن يشارك التطبيق تفاصيل المشروع مع النموذج.");
        for(Draft d:agenda)if(d.project.equals(p.name()))members.append("\n• ").append(d.text);
        new AlertDialog.Builder(host).setTitle(p.name()).setMessage(members).setView(box)
            .setNegativeButton("إلغاء",null).setPositiveButton("حفظ وربط",(a,b)->{
                try{
                    var value=json(new Project(p.name(),goal.getText().toString(),decision.getText().toString(),obstacle.getText().toString()));
                    if(!local.edit().putString(PREFIX+p.name(),value.toString()).commit()){tell("تعذر الحفظ");return;}
                    task.project=p.name();refresh.run();
                }catch(JSONException e){tell("تعذر حفظ المشروع");}
            }).setNeutralButton("حذف المشروع",(a,b)->new AlertDialog.Builder(host)
                .setMessage("حذف تفاصيل المشروع وفصل كل مهامه مع إبقاء المهام؟")
                .setNegativeButton("إلغاء",null).setPositiveButton("تأكيد الحذف",(x,y)->{
                    if(!local.edit().remove(PREFIX+p.name()).commit()){tell("تعذر الحذف");return;}
                    for(Draft d:agenda)if(d.project.equals(p.name()))d.project="";
                    refresh.run();
                }).show()).show();
    }
    private String encode()throws JSONException{
        var tasks=new JSONArray();var projects=new JSONArray();var alarms=new JSONArray();
        for(Draft d:agenda)tasks.put(new JSONObject().put("id",d.id).put("kind",d.debt?"debtDraft":"task")
            .put("text",d.text).put("worker",d.worker).put("project",d.project)
            .put("priority",d.urgent?"urgent":"normal").put("minutes",d.duration)
            .put("due",d.due==null?JSONObject.NULL:d.due.toString())
            .put("completed",d.completed==null?JSONObject.NULL:d.completed.toString())
            .put("status",d.debt?(d.recorded?"followed":"pending"):(d.done?"done":"open")));
        for(String key:local.getAll().keySet())if(key.startsWith(PREFIX))projects.put(json(get(key.substring(PREFIX.length()))));
        for(var time:AdenSchedule.TIMES){
            var r=new Reminder(time,AdenSchedule.ZONE,"daily",ReminderReceiver.requested(host),ReminderReceiver.enabled(host));
            alarms.put(new JSONObject().put("time",r.time().toString()).put("zone",r.zone().toString())
                .put("repeat",r.repeat()).put("requested",r.requested()).put("enabled",r.enabled()));
        }
        var n=note();
        return new JSONObject().put("version",3).put("items",tasks).put("projects",projects).put("reminders",alarms)
            .put("note",new JSONObject().put("id",n.id()).put("content",n.content())
                .put("edited",n.edited()==0?JSONObject.NULL:Instant.ofEpochMilli(n.edited()).toString())).toString(2);
    }
    void preview(){
        try{
            String data=encode();
            new AlertDialog.Builder(host).setTitle("نسخة JSON غير مشفرة • اختر التخزين الداخلي فقط")
                .setMessage(data).setNegativeButton("إلغاء",null).setPositiveButton("تصدير محلي",(a,b)->{
                    export=data;
                    try{
                        host.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE).setType("application/json")
                            .putExtra(Intent.EXTRA_LOCAL_ONLY,true).putExtra(Intent.EXTRA_TITLE,"organizer.json"),EXPORT);
                    }catch(RuntimeException e){export=null;tell("تعذر فتح تطبيق الملفات");}
                }).show();
        }catch(JSONException e){tell("تعذرت المعاينة");}
    }
    void finishExport(Uri uri){
        String data=export;export=null;
        if(data==null||uri==null)return;
        if(!"content".equals(uri.getScheme())||!"com.android.externalstorage.documents".equals(uri.getAuthority())){
            tell("لم يُكتب المحتوى. اختر التخزين الداخلي.");return;
        }
        new Thread(()->{
            try(var stream=host.getContentResolver().openOutputStream(uri,"wt")){
                if(stream==null)throw new java.io.IOException();
                stream.write(data.getBytes(StandardCharsets.UTF_8));
            }catch(Exception e){host.runOnUiThread(()->tell("تعذر إكمال التصدير"));return;}
            host.runOnUiThread(()->tell("اكتمل التصدير المحلي"));
        },"organizer-export").start();
    }
}
