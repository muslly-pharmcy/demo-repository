package com.musaly.secretary;
import org.junit.Test;
import static org.junit.Assert.*;
public class UnifiedRequestRouterTest {
    @Test public void vaguePlansAndGreetingsUseRealModel(){
        for(String x:new String[]{"ياخي كيف أرتب شغلي اليوم؟","السلام عليكم","ساعدني أفكر في خطة","باقي لنا شغل كثير ذلحين"})
            assertEquals(UnifiedRequestRouter.Kind.CHAT,UnifiedRequestRouter.route(x).kind);
    }
    @Test public void explicitLocalActionsRemainAvailable(){
        assertEquals(Assistant.Action.TASK,UnifiedRequestRouter.route("أضف مهمة مراجعة المخزون").local.action);
        assertEquals(Assistant.Action.DEBT,UnifiedRequestRouter.route("مسودة دين للمراجعة").local.action);
        assertEquals(Assistant.Action.SUMMARY,UnifiedRequestRouter.route("ملخص اليوم").local.action);
        assertEquals(Assistant.Action.READ,UnifiedRequestRouter.route("اقرأ مهامي").local.action);
        assertEquals(Assistant.Action.NEXT,UnifiedRequestRouter.route("متى التذكير القادم؟").local.action);
    }
    @Test public void noUnknownRequestBecomesAnAction(){
        for(String x:new String[]{"احذف كل المهام","أرسل رسالة","ادفع الدين","بكرة الساعة اثنين ذكرني"})
            assertEquals(UnifiedRequestRouter.Kind.CHAT,UnifiedRequestRouter.route(x).kind);
    }
    @Test public void noEmptyOrOversizedMessages(){
        assertEquals(UnifiedRequestRouter.Kind.INVALID,UnifiedRequestRouter.route(" ").kind);
        assertEquals(UnifiedRequestRouter.Kind.INVALID,UnifiedRequestRouter.route("أ".repeat(1201)).kind);
        assertEquals(UnifiedRequestRouter.Kind.INVALID,UnifiedRequestRouter.route("أضف مهمة "+"أ".repeat(501)).kind);
    }
}
