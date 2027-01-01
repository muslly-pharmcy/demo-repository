package com.musaly.nativechat;
import java.nio.charset.StandardCharsets;
public final class QwenNativeQualification {
    static byte[] b(String s){return s.getBytes(StandardCharsets.UTF_8);}
    public static void main(String[] args) {
        if(args.length!=1) throw new IllegalArgumentException("exact verified local file required");
        LocalNative.init();
        byte[][] roles={b("system"),b("user")};
        byte[][] msg={b("أنت مساعد شخصي. أجب بالعربية باختصار. لا تدّع تنفيذ أعمال. أعط الجواب النهائي فقط."),
                      b("رتب لي أولويتين اليوم: شراء الدواء العاجل قبل موعده ثم ترتيب المكتب. أجب بجملتين.")};
        long start=System.nanoTime();
        byte[] answer=LocalNative.generate(b(args[0]),roles,msg,1);
        if(answer==null||answer.length==0)throw new AssertionError("native returned empty");
        String s=new String(answer,StandardCharsets.UTF_8);
        if(s.contains("<|")||s.contains("<think>")||s.indexOf(0)>=0||!s.matches("(?s).*\\p{IsArabic}.*"))throw new AssertionError("not a final Arabic response");
        System.out.printf("PASS native JNI 4B final Arabic response, %.1fs, %d bytes%n",(System.nanoTime()-start)/1e9,answer.length);
        System.out.println("SYNTHETIC RESPONSE FOR REVIEW: "+s);
        System.out.println("LIMIT: a single synthetic host CPU response, not Arabic quality certification or physical phone proof.");
    }
}