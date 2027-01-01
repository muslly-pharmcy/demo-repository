package com.musaly.secretary;

import java.util.*;

/** Deterministic, local calculation tools. Not model-generated schedules or execution. */
final class PlanningMath {
    static final class Before {
        final int start,finish,appointment;
        Before(int s,int f,int a){start=s;finish=f;appointment=a;}
    }
    static Before beforeAppointment(String appointment,String duration,String buffer){
        int at=ManualPlanInput.minute(appointment,false),minutes=ManualPlanInput.duration(duration),gap=zeroToDay(buffer);
        if(minutes+gap>at)throw new IllegalArgumentException("لا تكفي ساعات هذا اليوم قبل الموعد؛ لا تغيّر الموعد.");
        return new Before(at-minutes-gap,at-gap,at);
    }
    static final class Parallel {
        final int mineEnd,workerStart,workerEnd,elapsed,personMinutes;
        final boolean fits;
        Parallel(int mine,int start,int end,int budget){
            mineEnd=mine;workerStart=start;workerEnd=end;elapsed=Math.max(mine,end);personMinutes=mine+end-start;
            fits=elapsed<=budget;
        }
    }
    static Parallel parallel(String budget,String mine,String delay,String other){
        int available=ManualPlanInput.duration(budget),a=ManualPlanInput.duration(mine),b=ManualPlanInput.duration(other),start=zeroToDay(delay);
        if(start+b>1440)throw new IllegalArgumentException("تجاوزت مهمة الموظف حدود يوم واحد.");
        return new Parallel(a,start,start+b,available);
    }
    static final class Queue {
        final int requiredMinutes,free,optionalMinutes;
        final boolean requiredFits,optionalFits;
        Queue(int budget,int req,int optional){
            requiredMinutes=req;optionalMinutes=optional;requiredFits=req<=budget;free=requiredFits?budget-req:0;
            optionalFits=requiredFits&&optional<=free;
        }
    }
    static Queue queue(String budget,String first,String second,String optional){
        return new Queue(ManualPlanInput.duration(budget),ManualPlanInput.duration(first)+ManualPlanInput.duration(second),ManualPlanInput.duration(optional));
    }
    private static int zeroToDay(String raw){
        if(raw!=null&&(raw.trim().equals("0")||raw.trim().equals("٠")||raw.trim().equals("۰")))return 0;
        return ManualPlanInput.duration(raw);
    }
}
