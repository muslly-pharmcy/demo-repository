package com.musaly.secretary;

import java.util.*;
import java.time.*;
import static com.musaly.secretary.ManualPlanInput.*;

/** One-day proposal. Only the UI can accept it. No database handle or external effects. */
final class PlanProposal {
    final List<ConstraintPlanner.Task> tasks;
    final ConstraintPlanner.Plan schedule;
    private final List<String> rows;
    private PlanProposal(List<String> input) {
        rows=List.copyOf(input);
        List<ConstraintPlanner.Task> parsed=new ArrayList<>();
        Set<String> workers=new LinkedHashSet<>();
        for(String line:rows){
            String[] f=fields(line,7);
            int start=minute(f[4],false),end=minute(f[5],true);
            require(f[3].matches("[01]")&&f[6].matches("0|[1-9][0-9]?"));
            require(f[0].length()<=100 && f[1].length()<=40 && start<end);
            workers.add(f[1]);
            parsed.add(new ConstraintPlanner.Task(Integer.toString(parsed.size()+1),f[0],f[1],
                f[0].toLowerCase(Locale.ROOT),duration(f[2]),Integer.parseInt(f[3]),start,
                false,f[6].equals("0")?null:f[6],end));
        }
        tasks=List.copyOf(parsed);
        List<ConstraintPlanner.Window> windows=new ArrayList<>();
        // Each task has its own hard window. The worker calendar is shared across these windows.
        for(String worker:workers)windows.add(new ConstraintPlanner.Window(worker,0,1440));
        schedule=ConstraintPlanner.propose(tasks,windows);
        require(schedule.state!=ConstraintPlanner.State.CLARIFY);
    }
    private static void require(boolean ok){ if(!ok)throw new IllegalArgumentException(); }
    private static String[] fields(String raw,int n){
        require(!raw.matches("(?s).*[\\p{Cc}\\p{Cf}<>].*"));
        String[] f=raw.split("\\|",-1);
        require(f.length==n);
        for(int i=0;i<n;i++){f[i]=f[i].trim();require(!f[i].isEmpty());}
        return f;
    }
    private static void grounded(String source,int index,String value){
        if(index==0||index==1){
            require(source.contains(value));
        } else if(index==2||index==4||index==5){
            String pattern="(?<![0-9:.,-])"+java.util.regex.Pattern.quote(digits(value))+"(?![0-9:])";
            require(java.util.regex.Pattern.compile(pattern).matcher(digits(source)).find());
        }
    }
    static PlanProposal extract(String output,String user,PlanProposal approved){
        if(output.startsWith("EDIT|")){
            require(approved!=null);
            String[] edit=fields(output,4);
            require(edit[1].matches("[1-9][0-9]?"));
            int i=Integer.parseInt(edit[1])-1;
            require(i<approved.rows.size());
            int col=List.of("title","worker","minutes","priority","start","end").indexOf(edit[2]);
            require(col>0);
            grounded(user,col,edit[3]);
            List<String> next=new ArrayList<>(approved.rows);
            String[] task=fields(next.get(i),7);
            task[col]=edit[3];
            next.set(i,String.join("|",task));
            return new PlanProposal(next);
        }
        require(output.startsWith("PLAN\n")&&approved==null);
        String[] lines=output.substring(5).split("\n",-1);
        require(lines.length<=12);
        for(String line:lines){
            String[] f=fields(line,7);
            for(int i=0;i<6;i++)grounded(user,i,f[i]);
        }
        return new PlanProposal(Arrays.asList(lines));
    }
    String facts(){return String.join("\n",rows);}
    private ConstraintPlanner.Task task(String id){return tasks.get(Integer.parseInt(id)-1);}
    String preview(){
        StringBuilder b=new StringBuilder("فهمت طلبك كخطة ليوم واحد بتوقيت عدن. راجع الأوقات والمسؤولين.");
        for(var t:tasks)b.append("\n").append(t.id).append(" • ").append(t.title).append(" — ").append(t.worker)
            .append(" • ").append(t.minutes).append(" د").append(t.priority==1?" • عاجل":" • عادي")
            .append(" • ").append(time(t.earliest)).append("–").append(time(t.deadline))
            .append(t.prerequisite==null?"":" • بعد "+t.prerequisite);
        b.append("\n\nالجدول المقترح");
        for(var s:schedule.slots)b.append("\n").append(time(s.start)).append("–").append(time(s.end))
            .append(" • ").append(s.worker).append(" • ").append(task(s.taskId).title);
        for(var d:schedule.deferred)b.append("\nاقتراح تأجيل أو تفويض • ").append(task(d.taskId).title);
        return b.toString();
    }
    List<Draft> additions(LocalDate day,List<Draft> saved){
        List<Draft> next=new ArrayList<>(saved);
        for(var slot:schedule.slots){
            var t=task(slot.taskId);
            Draft d=new Draft(false,t.title,false);
            d.worker=t.worker;d.duration=t.minutes;d.urgent=t.priority==1;
            d.due=day.atStartOfDay(AdenSchedule.ZONE).plusMinutes(slot.start).toInstant();
            require(!Agenda.conflict(next,d,d.due,d.duration));
            next.add(d);
        }
        require(next.size()>saved.size());
        return new ArrayList<>(next.subList(saved.size(),next.size()));
    }
}
