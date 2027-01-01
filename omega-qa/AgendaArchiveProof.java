package com.musaly.secretary;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;

public final class AgendaArchiveProof {
    private static char[] pass(){return "synthetic passphrase QA only".toCharArray();}
    private static Draft row(String text){return new Draft(false,text,false);}
    private static void require(boolean ok){if(!ok) throw new AssertionError();}
    interface Trial{void run() throws Exception;}
    private static void rejected(Trial t) throws Exception {
        try{t.run();throw new AssertionError("invalid archive accepted");}
        catch(IllegalArgumentException|java.security.GeneralSecurityException expected){}
    }
    public static void main(String[] args) throws Exception {
        Draft a=row("مهمة الاختبار العدني");a.due=Instant.parse("2027-01-01T12:00:00Z");a.urgent=true;a.duration=20;
        Draft b=new Draft(true,"مسودة اختبار فقط",false);b.recorded=true;
        Draft c=new Draft(false,"تمت المهمة",true);c.completed=Instant.parse("2027-01-01T12:00:00Z");
        List<Draft> original=List.of(a,b,c);String saved=Agenda.encode(original);
        byte[] encrypted=AgendaArchive.seal(original,pass());
        require(saved.equals(Agenda.encode(AgendaArchive.open(encrypted,pass()))));
        require(!new String(encrypted,java.nio.charset.StandardCharsets.UTF_8).contains(a.text));
        System.out.println("PASS encrypted Arabic agenda, IDs and fields round trip");
        require(!Arrays.equals(encrypted,AgendaArchive.seal(original,pass())));
        System.out.println("PASS unique random archive salt and nonce");
        rejected(()->AgendaArchive.open(encrypted,"incorrect passphrase".toCharArray()));
        System.out.println("PASS wrong passphrase rejected");
        final byte[] altered=encrypted.clone();altered[altered.length-1]^=1;
        rejected(()->AgendaArchive.open(altered,pass()));
        rejected(()->AgendaArchive.open(Arrays.copyOf(encrypted,encrypted.length-1),pass()));
        System.out.println("PASS tampering and truncation rejected");
        final byte[] badMagic=encrypted.clone();badMagic[0]^=1;
        rejected(()->AgendaArchive.open(badMagic,pass()));
        rejected(()->AgendaArchive.open(new byte[AgendaArchive.MAX_ARCHIVE+1],pass()));
        rejected(()->AgendaArchive.seal(original,"short".toCharArray()));
        System.out.println("PASS invalid header, size and weak length rejected");
        List<Draft> merged=AgendaArchive.merge(List.of(a),AgendaArchive.open(encrypted,pass()));
        require(saved.equals(Agenda.encode(merged)));
        require(saved.equals(Agenda.encode(AgendaArchive.merge(merged,merged))));
        require(saved.equals(Agenda.encode(original)));
        System.out.println("PASS non-destructive and idempotent merge");
        Draft conflict=row("different");conflict.id=a.id;
        rejected(()->AgendaArchive.merge(original,List.of(conflict)));
        rejected(()->AgendaArchive.seal(List.of(a,a),pass()));
        require(saved.equals(Agenda.encode(original)));
        System.out.println("PASS conflicting and repeated IDs rejected");
    }
}
