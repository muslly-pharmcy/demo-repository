package com.musaly.secretary;
import java.util.*;

/** Deterministic supplemental scheduler, not a conversational model or execution engine.
 * Only schedule explicit user-confirmed structured inputs. One day, integer minutes,
 * nonpreemptive tasks, fixed worker, optional prerequisite. Greedy proposal, not optimizer.
 */
final class ConstraintPlanner {
    static final int MAX_TASKS=64, MAX_WINDOWS=32, DAY=1440;
    enum State { CLARIFY, DRAFT, DRAFT_REQUIRED_UNPLACED }
    enum Why { NO_WINDOW, PREREQUISITE_DEFERRED }
    static final class Task {
        final String id, title, worker, workKey, prerequisite;
        final Integer minutes; final int priority, earliest, deadline; final boolean required;
        Task(String id,String title,String worker,String workKey,Integer minutes,int priority,
             int earliest,boolean required,String prerequisite){
            this(id,title,worker,workKey,minutes,priority,earliest,required,prerequisite,DAY);
        }
        Task(String id,String title,String worker,String workKey,Integer minutes,int priority,
             int earliest,boolean required,String prerequisite,int deadline){
            this.deadline=deadline;
            this.id=id;this.title=title;this.worker=worker;this.workKey=workKey;this.minutes=minutes;
            this.priority=priority;this.earliest=earliest;this.required=required;this.prerequisite=prerequisite;
        }
    }
    static final class Window {
        final String worker; final int start,end;
        Window(String worker,int start,int end){this.worker=worker;this.start=start;this.end=end;}
    }
    static final class Slot {
        final String taskId,worker; final int start,end;
        Slot(String taskId,String worker,int start,int end){this.taskId=taskId;this.worker=worker;this.start=start;this.end=end;}
    }
    static final class Deferred {
        final String taskId; final Why reason;
        Deferred(String taskId,Why reason){this.taskId=taskId;this.reason=reason;}
    }
    static final class Plan {
        final State state; final List<Slot> slots; final List<Deferred> deferred; final String clarification;
        final int personMinutes, elapsedMinutes;
        final boolean requiresUserReview=true;
        private Plan(State state,List<Slot> slots,List<Deferred> deferred,String clarification){
            this.state=state;this.slots=Collections.unmodifiableList(new ArrayList<>(slots));
            this.deferred=Collections.unmodifiableList(new ArrayList<>(deferred));this.clarification=clarification;
            int total=0,lo=DAY,hi=0;
            for(Slot s:slots){total+=s.end-s.start;lo=Math.min(lo,s.start);hi=Math.max(hi,s.end);}
            personMinutes=total;elapsedMinutes=slots.isEmpty()?0:hi-lo;
        }
    }
    private static boolean text(String s){return s!=null&&!s.trim().isEmpty()&&s.length()<=200;}
    private static String check(List<Task> tasks,List<Window> windows){
        if(tasks==null||tasks.isEmpty()||tasks.size()>MAX_TASKS)return "حدد المهام المطلوبة أولاً، دون افتراض مهام.";
        if(windows==null||windows.isEmpty()||windows.size()>MAX_WINDOWS)return "حدد وقت العمل المتاح لكل شخص.";
        Set<String> ids=new HashSet<>(),keys=new HashSet<>(),workers=new HashSet<>();
        Map<String,Task> byId=new HashMap<>();
        for(Window w:windows){
            if(w==null||!text(w.worker)||w.start<0||w.end>DAY||w.start>=w.end)return "راجع أوقات العمل المتاحة.";
            for(Window other:windows)if(other!=null&&w!=other&&w.worker.equals(other.worker)&&w.start<other.end&&other.start<w.end)
                return "توجد أوقات عمل متداخلة للشخص نفسه.";
            workers.add(w.worker);
        }
        // Also catches duplicated same instance windows.
        for(int i=0;i<windows.size();i++)for(int j=i+1;j<windows.size();j++){
            Window a=windows.get(i),b=windows.get(j);
            if(a.worker.equals(b.worker)&&a.start<b.end&&b.start<a.end)return "توجد أوقات عمل متداخلة للشخص نفسه.";
        }
        for(Task t:tasks){
            if(t==null||!text(t.id)||!text(t.title)||!text(t.worker)||!text(t.workKey)||!workers.contains(t.worker))
                return "حدد هوية كل مهمة والشخص المكلف ونطاق العمل.";
            if(!ids.add(t.id)||!keys.add(t.workKey))return "راجع تكرار المهمة أو نطاق العمل.";
            if(t.minutes==null||t.minutes<=0||t.minutes>DAY)return "حدد مدة صحيحة لكل مهمة؛ لن أفترضها.";
            if(t.priority<0||t.priority>100||t.earliest<0||t.earliest>=DAY||t.deadline<=t.earliest||t.deadline>DAY)return "راجع الأولوية ووقت البدء.";
            byId.put(t.id,t);
        }
        for(Task t:tasks){
            Set<String> seen=new HashSet<>();Task cur=t;
            while(cur.prerequisite!=null){
                if(!seen.add(cur.id)||!byId.containsKey(cur.prerequisite))return "راجع متطلبات ترتيب المهام.";
                cur=byId.get(cur.prerequisite);
            }
        }
        return null;
    }
    static Plan propose(List<Task> rawTasks,List<Window> rawWindows){
        List<Task> tasks=rawTasks==null?null:new ArrayList<>(rawTasks);
        List<Window> windows=rawWindows==null?null:new ArrayList<>(rawWindows);
        String err=check(tasks,windows);
        if(err!=null)return new Plan(State.CLARIFY,Collections.emptyList(),Collections.emptyList(),err);
        List<Task> ordered=new ArrayList<>(tasks);
        // A prerequisite inherits the highest lexicographic (required, priority)
        // demand of each confirmed dependent, including transitive dependents.
        // Only the ordering rank changes: never invent/alter tasks, duration, worker,
        // requirement flags, calendar or dependencies. The graph was validated above.
        Map<String,Task> byId=new HashMap<>();
        Map<String,Integer> rank=new HashMap<>();
        for(Task t:tasks){byId.put(t.id,t);rank.put(t.id,t.priority+(t.required?101:0));}
        for(Task t:tasks){
            int demand=t.priority+(t.required?101:0);
            for(String pre=t.prerequisite;pre!=null;pre=byId.get(pre).prerequisite)
                rank.put(pre,Math.max(rank.get(pre),demand));
        }
        ordered.sort(Comparator.comparingInt((Task t)->rank.get(t.id)).reversed());
        windows.sort(Comparator.comparingInt(w->w.start));
        List<Slot> slots=new ArrayList<>(); List<Deferred> deferred=new ArrayList<>();
        Map<String,Slot> placed=new HashMap<>();Set<String> rejected=new HashSet<>();
        boolean requiredUnplaced=false;
        while(!ordered.isEmpty()){
            Task chosen=null;
            for(Task t:ordered)if(t.prerequisite==null||placed.containsKey(t.prerequisite)||rejected.contains(t.prerequisite)){chosen=t;break;}
            if(chosen==null)throw new IllegalStateException("Validated dependency graph unresolved");
            ordered.remove(chosen);
            Why reason=Why.NO_WINDOW;Slot candidate=null;
            if(chosen.prerequisite!=null&&rejected.contains(chosen.prerequisite))reason=Why.PREREQUISITE_DEFERRED;
            else{
                int ready=chosen.earliest;
                if(chosen.prerequisite!=null)ready=Math.max(ready,placed.get(chosen.prerequisite).end);
                for(Window w:windows){
                    if(!w.worker.equals(chosen.worker))continue;
                    int start=Math.max(w.start,ready);
                    List<Slot> workerSlots=new ArrayList<>();
                    for(Slot s:slots)if(s.worker.equals(chosen.worker))workerSlots.add(s);
                    workerSlots.sort(Comparator.comparingInt(s->s.start));
                    for(Slot s:workerSlots){
                        if(s.end<=start)continue;
                        if(start+chosen.minutes<=s.start)break;
                        start=s.end;
                    }
                    if(start+chosen.minutes<=Math.min(w.end,chosen.deadline)){candidate=new Slot(chosen.id,chosen.worker,start,start+chosen.minutes);break;}
                }
            }
            if(candidate==null){deferred.add(new Deferred(chosen.id,reason));rejected.add(chosen.id);requiredUnplaced|=chosen.required;}
            else{slots.add(candidate);placed.put(chosen.id,candidate);}
        }
        slots.sort(Comparator.comparingInt((Slot s)->s.start).thenComparing(s->s.worker));
        Plan output=new Plan(requiredUnplaced?State.DRAFT_REQUIRED_UNPLACED:State.DRAFT,slots,deferred,null);
        if(!valid(tasks,windows,output))throw new IllegalStateException("Invalid schedule invariant");
        return output;
    }
    /** Independent arithmetic/scope check; does not claim this greedy schedule optimal. */
    static boolean valid(List<Task> tasks,List<Window> windows,Plan p){
        if(p==null||p.state==State.CLARIFY||check(tasks,windows)!=null)return false;
        Map<String,Task> byId=new HashMap<>();for(Task t:tasks)byId.put(t.id,t);
        Map<String,Slot> slots=new HashMap<>();Set<String> ids=new HashSet<>();
        int total=0,lo=DAY,hi=0;boolean requiredUnplaced=false;
        for(Slot s:p.slots){
            Task t=byId.get(s.taskId);
            if(t==null||!ids.add(s.taskId)||!t.worker.equals(s.worker)||s.start<t.earliest||s.end>t.deadline||s.end-s.start!=t.minutes)return false;
            boolean inside=false;
            for(Window w:windows)if(w.worker.equals(s.worker)&&w.start<=s.start&&s.end<=w.end)inside=true;
            if(!inside)return false;
            for(Slot other:slots.values())if(other.worker.equals(s.worker)&&s.start<other.end&&other.start<s.end)return false;
            slots.put(s.taskId,s);total+=s.end-s.start;lo=Math.min(lo,s.start);hi=Math.max(hi,s.end);
        }
        for(Slot s:p.slots){String pre=byId.get(s.taskId).prerequisite;if(pre!=null&&(!slots.containsKey(pre)||slots.get(pre).end>s.start))return false;}
        for(Deferred d:p.deferred){Task t=byId.get(d.taskId);if(t==null||!ids.add(d.taskId)||d.reason==null)return false;requiredUnplaced|=t.required;}
        return ids.size()==tasks.size()&&total==p.personMinutes&&p.elapsedMinutes==(p.slots.isEmpty()?0:hi-lo)
          &&p.state==(requiredUnplaced?State.DRAFT_REQUIRED_UNPLACED:State.DRAFT);
    }
}

