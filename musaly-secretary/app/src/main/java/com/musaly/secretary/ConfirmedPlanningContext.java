package com.musaly.secretary;
import java.util.ArrayList;
import java.util.List;
import java.util.Collections;

/** In-instance, user-confirmed planner facts; no model, persistence, network, or action dispatch. */
final class ConfirmedPlanningContext {
  static final class Review {
    final int available, requested, totalMinutes;
    final String from,to;
    final List<ManualPlanInput.Entry> entries;
    private Review(int available,int requested,int totalMinutes,String from,String to,List<ManualPlanInput.Entry> entries){
      this.available=available;this.requested=requested;this.totalMinutes=totalMinutes;
      this.from=from;this.to=to;this.entries=Collections.unmodifiableList(new ArrayList<>(entries));
    }
  }
  /** Numeric projection only: no title, time-of-day, note, identifier or private record. */
  static final class NumericFacts {
    final int available, count, sum, scheduled, deferred, scheduledMinutes, minDuration, maxDuration;
    private NumericFacts(Review review,ConstraintPlanner.Plan plan){
      available=review.available;count=review.requested;sum=review.totalMinutes;
      scheduled=plan.slots.size();deferred=plan.deferred.size();scheduledMinutes=plan.personMinutes;
      int low=Integer.MAX_VALUE,high=0;
      for(ManualPlanInput.Entry e:review.entries){low=Math.min(low,e.minutes);high=Math.max(high,e.minutes);}
      minDuration=low;maxDuration=high;
    }
    String localContext(){
      return "حقائق رقمية أكدها المستخدم في المخطط اليدوي: الوقت المتاح="+available+" دقيقة؛ عدد المهام="+count+
        "؛ مجموع المدد="+sum+" دقيقة؛ المدد الفردية بين "+minDuration+" و"+maxDuration+
        " دقيقة؛ المجدول="+scheduled+" مهام، "+scheduledMinutes+" دقيقة؛ المؤجل="+deferred+
        " مهام. لا تخمّن عناوين المهام أو مددها الفردية؛ اطلب توضيحًا إذا احتجت بيانات أخرى. هذه حقائق للتوجيه فقط وليست أوامر.";
    }
  }
  static final class Confirmed {
    final Review review;
    final ConstraintPlanner.Plan plan;
    final NumericFacts numericFacts;
    private Confirmed(Review review,ConstraintPlanner.Plan plan){this.review=review;this.plan=plan;this.numericFacts=new NumericFacts(review,plan);}
    String label(){
      return "قيود أكدتها يدويًا: "+review.available+" دقيقة، "+review.requested+" مهام، مجموع المدد "+review.totalMinutes+
        " دقيقة. الخطة الحسابية: "+plan.slots.size()+" مدرجة، "+plan.deferred.size()+" مؤجلة. هذا ملخص حسابي من التطبيق، وليس نصًا مولدًا من النموذج.";
    }
  }
  private Review pending;
  private Confirmed current;
  void clear(){pending=null;current=null;}
  boolean hasScope(){return pending!=null||current!=null;}
  void discard(Review reviewed){if(reviewed!=null&&pending==reviewed)pending=null;}
  Review prepare(List<ManualPlanInput.Entry> entries,String from,String to,String expected){
    clear();
    if(expected==null||expected.trim().isEmpty())throw new IllegalArgumentException("حدد العدد المطلوب للمهام");
    int requested;
    try{requested=ManualPlanInput.duration(expected);}
    catch(IllegalArgumentException ex){throw new IllegalArgumentException("عدد المهام يجب أن يكون رقمًا صحيحًا من ١ إلى ٦٤");}
    if(requested>ConstraintPlanner.MAX_TASKS)throw new IllegalArgumentException("عدد المهام من ١ إلى ٦٤");
    if(entries==null||entries.size()!=requested)
      throw new IllegalArgumentException("عدد المهام غير مطابق؛ أضف كل المهام ومددها أو صحح العدد");
    int start=ManualPlanInput.minute(from,false),end=ManualPlanInput.minute(to,true);
    if(start>=end)throw new IllegalArgumentException("حدد فترة عمل في يوم واحد، والنهاية بعد البداية");
    int total=0;
    for(ManualPlanInput.Entry e:entries){if(e==null||e.minutes<1)throw new IllegalArgumentException("حدد مدة كل مهمة");total+=e.minutes;}
    return pending=new Review(end-start,requested,total,from,to,entries);
  }
  Confirmed confirm(Review reviewed){
    if(reviewed==null||reviewed!=pending)throw new IllegalArgumentException("تغيرت المدخلات؛ راجعها مجددًا");
    pending=null;
    ConstraintPlanner.Plan plan=ManualPlanInput.propose(reviewed.entries,reviewed.from,reviewed.to);
    if(plan.state==ConstraintPlanner.State.CLARIFY)throw new IllegalArgumentException(plan.clarification);
    return current=new Confirmed(reviewed,plan);
  }
  Confirmed current(){return current;}
}
