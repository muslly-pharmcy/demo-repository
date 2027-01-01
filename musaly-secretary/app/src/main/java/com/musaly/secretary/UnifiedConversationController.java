package com.musaly.secretary;

import java.util.*;
import static com.musaly.secretary.ConversationSession.*;

/** Model output has no path to Assistant.parse or to a write-capable repository. */
final class UnifiedConversationController implements ModelProvider {
    private final ModelProvider local;
    private volatile PlanProposal approved,pending;
    private volatile String user="";
    private static final String CLARIFY="ما المهام ومددها ومن سيتولاها؟ اكتب أوقات البداية والنهاية مثل 09:00 و10:00.";
    UnifiedConversationController(ModelProvider local){this.local=local;}
    static UnifiedRequestRouter.Decision route(String input){return UnifiedRequestRouter.route(input);}
    public ModelState state(){return local.state();}
    public void stop(){local.stop();}
    public String modelLabel(){return local.modelLabel();}
    public long timeoutMillis(){return local.timeoutMillis();}
    public int contextChars(){return local.contextChars();}
    public int historyPairs(){return local.historyPairs();}
    void reset(){approved=null;pending=null;user="";}
    void start(String input){user=input;pending=null;}
    PlanProposal pending(){return pending;}
    boolean approve(PlanProposal plan){
        if(plan==null||plan!=pending)return false;
        approved=plan;pending=null;return true;
    }
    String instruction(){
        PlanProposal p=approved;
        return PlanProtocol.RULES+(p==null?"":"\nقيود وافقت عليها لهذه الجلسة فقط، عدّل حقلاً واحداً عبر EDIT:\n"+p.facts());
    }
    public Result generateFinal(List<Message> prompt,Cancellation cancellation){
        String source=user;
        var base=approved;
        Result r=local.generateFinal(prompt,cancellation);
        if(r==null||r.completion!=Completion.FINAL||!acceptableFinal(r.finalText))return r;
        if(cancellation.isRequested())return new Result(Completion.CANCELLED,null);
        String raw=r.finalText.trim(),answer;
        if(raw.equals("DENY"))answer="لا أملك صلاحية هذا الإجراء. أستطيع مساعدتك بصياغة مسودة تراجعها بنفسك.";
        else if((raw.startsWith("CHAT|")||raw.startsWith("ASK|"))&&raw.indexOf('|')==raw.lastIndexOf('|')
                && !raw.contains("\n")&&!raw.endsWith("|")){
            answer=raw.substring(raw.indexOf('|')+1).trim();
        }else{
            try{
                PlanProposal p=PlanProposal.extract(raw,source,base);
                answer=p.preview();
                if(answer.length()>MAX_REPLY_CHARS||p.facts().getBytes(java.nio.charset.StandardCharsets.UTF_8).length>1800)
                    throw new IllegalArgumentException();
                if(!cancellation.isRequested())pending=p;
            }catch(IllegalArgumentException invalid){
                answer=base==null?CLARIFY:"أي مهمة وأي قيد تريد تعديله؟ اذكر القيمة الجديدة فقط، أو امسح السياق لخطة جديدة.";
            }
        }
        return new Result(Completion.FINAL,answer);
    }
}
