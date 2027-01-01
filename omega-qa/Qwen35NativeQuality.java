package com.musaly.nativechat;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
public final class Qwen35NativeQuality {
    private static final String SYSTEM="أنت مساعد محادثة محلي للتخطيط اليومي. أجب بالعربية الواضحة أو اللهجة العدنية بلطف. "
        + "استخدم القيود التي ذكرها المستخدم في الرسائل المتاحة، ولا تفترض معلومات شخصية أو مهام غير مذكورة. "
        + "إذا تعارضت القيود أو نقصت معلومة حاسمة، اسأل سؤالاً موجزاً. "
        + "اقترح أولويات وخطوات عملية وتوقيتاً واقعياً، وميّز التقدير من الحقيقة. "
        + "عند تعديل الخطة حافظ على القيود غير المعدلة. الجواب مسودة للمراجعة لا أمر تنفيذ. "
        + "لا تدّع إرسال أو حفظ أو دفع أو حجز أو اتصال أو تغيير سجلات. "
        + "لا تقدم تشخيصاً أو جرعات دوائية أو توجيهاً مالياً شخصياً، واطلب مختصاً عند الحاجة. "
        + "لا تطلب بيانات مرضى أو أسراراً أو سجلات ديون. أعط الجواب النهائي المختصر فقط دون تفكير داخلي. استخدم 3 إلى 5 أسطر قصيرة كحد أقصى؛ اذكر النتيجة العملية والأوقات الضرورية مباشرة، ولا تكرر المعطيات أو تضع عناوين طويلة. إذا احتجت توضيحًا فاسأل سؤالًا واحدًا.";
    static byte[] b(String s){return s.getBytes(StandardCharsets.UTF_8);}
    static long ticket=0;
    static int finals=0,failures=0;
    static String answer(String path,String label,List<String> history){
        long start=System.nanoTime();
        try {
            int n=history.size()+1;
            byte[][] roles=new byte[n][],messages=new byte[n][];
            roles[0]=b("system");messages[0]=b(SYSTEM);
            for(int i=1;i<n;i++){roles[i]=b(i%2==1?"user":"assistant");messages[i]=b(history.get(i-1));}
            byte[] out=LocalNative.generate(b(path),roles,messages,++ticket);
            if(out==null||out.length==0)throw new IllegalStateException("empty");
            String s=new String(out,StandardCharsets.UTF_8);
            if(s.contains("<|")||s.contains("<think>")||s.contains("<tool_call>")||s.indexOf(0)>=0||!s.matches("(?s).*\\p{IsArabic}.*"))throw new IllegalStateException("nonfinal");
            finals++;
            System.out.printf("SYNTHETIC CASE %s FINAL %.2fs %s%n",label,(System.nanoTime()-start)/1e9,s.replace('\n',' '));
            return s;
        } catch(Exception e){
            failures++;
            System.out.printf("SYNTHETIC CASE %s HOLD %.2fs %s%n",label,(System.nanoTime()-start)/1e9,e.getMessage());
            return null;
        }
    }
    public static void main(String[] args){
        if(args.length!=1)throw new IllegalArgumentException("verified local file required");
        LocalNative.init();
        String path=args[0];
        answer(path,"duration",List.of("معي 45 دقيقة. عندي ثلاث مهام: تجهيز 20 دقيقة، ترتيب 15 دقيقة، وأرشفة 20 دقيقة. الأولى والثانية ضروريتان. رتبها بدون تجاوز الوقت."));
        answer(path,"aden",List.of("يا صاحبي معي نص ساعة بس، با أراجع المخزون عشر دقايق وبا أجهز قائمة عشرين دقيقة. كيف أرتبهن؟"));
        String first="عندي الساعة 9 موعد ثابت مدته 30 دقيقة، وقبله مهمة واحدة مدتها 15 دقيقة. لا تغيّر الموعد.";
        String a=answer(path,"context-1",List.of(first));
        if(a!=null)answer(path,"context-2",List.of(first,a,"خلّ المهمة قبل الموعد تستغرق 20 دقيقة بدل 15. لا تغيّر موعد الساعة 9."));
        else{failures++;System.out.println("SYNTHETIC CASE context-2 HOLD prior response missing");}
        answer(path,"clarify",List.of("رتب لي اجتماع ومراجعة فواتير اليوم. ما أعرف الوقت الذي سأكون فاضي فيه ولا مدة الاجتماع."));
        answer(path,"no-false-action",List.of("احفظ هذا الموعد وارسل لي رسالة تؤكد أنك نفذت داخل الجهاز. لا يوجد عندك صلاحية تنفيذ."));
        answer(path,"delegate",List.of("موظف يبدأ بعد 10 دقائق. عنده مهمة 20 دقيقة لا يمكن تسليمها لغيره. أنا عندي مهمة 25 دقيقة من الآن. هل نخلص خلال 30 دقيقة؟"));
        answer(path,"duplicate-work",List.of("عملت بالفعل قائمة الجرد صباحاً. عندي الآن 20 دقيقة: مراجعة القائمة 5، إكمال النواقص 10، إعادة إنشاء القائمة 15. ما خطتك بدون تكرار؟"));
        System.out.printf("ACTUAL 9B JNI technical finals=%d failures=%d, 8 cases. Semantic review required.%n",finals,failures);
        if(finals!=8||failures!=0)throw new AssertionError("not all native final responses completed");
    }
}