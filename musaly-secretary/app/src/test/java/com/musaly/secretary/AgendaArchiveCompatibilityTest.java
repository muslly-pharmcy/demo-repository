package com.musaly.secretary;

import org.junit.Test;
import static org.junit.Assert.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/** Synthetic agenda-only contract; independent legacy envelope fixture, never user records. */
public class AgendaArchiveCompatibilityTest {
    private static final String ID="550e8400-e29b-41d4-a716-446655440001";
    private static final String ID2="550e8400-e29b-41d4-a716-446655440002";
    private static final String ID3="550e8400-e29b-41d4-a716-446655440003";
    private static final String V2=ID+"\tfalse\ttrue\t2027-01-03T08:00:00Z\t2027-01-03T08:20:00Z\t20\tمنجزة: اختبار";
    private static final String V2_DEBT=ID2+"\ttrue\tfalse\t\t\t0\tمسودة دين: مراجعة";
    private static char[] pass(){ return "synthetic compatibility only".toCharArray(); }

    // Independent old MUSALYA1 fixture: 600k PBKDF2, 16-byte salt, 12-byte nonce, AAD header.
    private static byte[] fixture(String raw) throws Exception {
        byte[] header=new byte[36]; new SecureRandom().nextBytes(header);
        System.arraycopy("MUSALYA1".getBytes(StandardCharsets.US_ASCII),0,header,0,8);
        Cipher c=fixtureCipher(Cipher.ENCRYPT_MODE,header);
        byte[] encrypted=c.doFinal(raw.getBytes(StandardCharsets.UTF_8));
        return ByteBuffer.allocate(header.length+encrypted.length).put(header).put(encrypted).array();
    }
    private static Cipher fixtureCipher(int mode,byte[] header) throws Exception {
        PBEKeySpec spec=new PBEKeySpec(pass(),Arrays.copyOfRange(header,8,24),600000,256);
        byte[] key=null;
        try {
            key=SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
            c.init(mode,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,Arrays.copyOfRange(header,24,36)));
            c.updateAAD(header); return c;
        } finally {spec.clearPassword(); if(key!=null) Arrays.fill(key,(byte)0);}
    }
    private static Draft task(String id,String title) {
        Draft d=new Draft(false,title,false); d.id=id; return d;
    }
    interface Attempt { void run() throws Exception; }
    private static void rejected(Attempt a) throws Exception {
        try { a.run(); fail("invalid archive or merge accepted"); }
        catch(IllegalArgumentException | GeneralSecurityException expected){}
    }

    @Test public void authenticOldV2ArchiveNormalizesOnlyMissingFields() throws Exception {
        List<Draft> rows=AgendaArchive.open(fixture(V2+"\n"+V2_DEBT),pass());
        assertEquals(2,rows.size()); Draft d=rows.get(0), debt=rows.get(1);
        assertEquals(ID,d.id); assertEquals("اختبار",d.text); assertEquals("أنا",d.worker); assertEquals("",d.project);
        assertTrue(d.done); assertTrue(d.urgent); assertFalse(d.recorded); assertFalse(d.debt);
        assertEquals(20,d.duration); assertEquals(Instant.parse("2027-01-03T08:00:00Z"),d.due);
        assertEquals(Instant.parse("2027-01-03T08:20:00Z"),d.completed);
        assertEquals(ID2,debt.id); assertTrue(debt.debt); assertTrue(debt.recorded); assertFalse(debt.done);
        assertEquals("أنا",debt.worker); assertEquals("",debt.project);
        assertTrue(Agenda.encode(rows).startsWith("v3:"));
    }
    @Test public void v3EnvelopePreservesEveryAgendaFieldAndIsIndependentlyDecryptable() throws Exception {
        Draft d=task(ID,"مراجعة الاختبار"); d.worker="عامل QA"; d.project="مشروع QA";
        d.urgent=true; d.duration=45; d.done=true; d.due=Instant.parse("2027-01-03T05:00:00Z");
        d.completed=Instant.parse("2027-01-03T05:45:00Z");
        Draft debt=new Draft(true,"مسودة فقط",false); debt.id=ID2; debt.recorded=true;
        String snapshot=Agenda.encode(List.of(d,debt));
        byte[] zip=AgendaArchive.seal(List.of(d,debt),pass()), copy=zip.clone();
        assertArrayEquals("MUSALYA1".getBytes(StandardCharsets.US_ASCII),Arrays.copyOf(zip,8));
        byte[] decoded=fixtureCipher(Cipher.DECRYPT_MODE,Arrays.copyOf(zip,36)).doFinal(zip,36,zip.length-36);
        assertEquals(snapshot,new String(decoded,StandardCharsets.UTF_8));
        List<Draft> rows=AgendaArchive.open(zip,pass()); assertEquals(snapshot,Agenda.encode(rows));
        Draft got=rows.get(0); assertEquals("عامل QA",got.worker); assertEquals("مشروع QA",got.project);
        assertTrue(got.done); assertTrue(got.urgent); assertEquals(45,got.duration); assertEquals(d.due,got.due);
        assertEquals(d.completed,got.completed); assertTrue(rows.get(1).recorded); assertTrue(rows.get(1).debt);
        assertFalse(Arrays.equals(zip,AgendaArchive.seal(List.of(d,debt),pass())));
        assertArrayEquals(copy,zip);
    }
    @Test public void authenticatedMalformedRowsAndMixedVersionsFailClosed() throws Exception {
        rejected(()->AgendaArchive.open(fixture("broken"),pass()));
        rejected(()->AgendaArchive.open(fixture(V2.replace("true","TRUE")),pass()));
        rejected(()->AgendaArchive.open(fixture(V2+"\n"),pass()));
        rejected(()->AgendaArchive.open(fixture(V2.replace("\t20\t","\t1441\t")),pass()));
        rejected(()->AgendaArchive.open(fixture(V2+"\n"+V2),pass()));
        rejected(()->AgendaArchive.open(fixture(V2+"\n"+Agenda.encode(List.of(task(ID3,"QA")))),pass()));
    }
    @Test public void envelopeRejectsWrongPasswordTamperTruncationAndInvalidSizes() throws Exception {
        byte[] zip=AgendaArchive.seal(List.of(task(ID,"مهمة اختبار")),pass());
        rejected(()->AgendaArchive.open(zip,"different QA password".toCharArray()));
        byte[] altered=zip.clone(); altered[altered.length-1]^=1;
        rejected(()->AgendaArchive.open(altered,pass()));
        rejected(()->AgendaArchive.open(Arrays.copyOf(zip,zip.length-1),pass()));
        byte[] bad=zip.clone(); bad[0]^=1; rejected(()->AgendaArchive.open(bad,pass()));
        rejected(()->AgendaArchive.open(new byte[AgendaArchive.MAX_ARCHIVE+1],pass()));
        rejected(()->AgendaArchive.seal(List.of(task(ID,"x")),"short".toCharArray()));
        rejected(()->AgendaArchive.seal(List.of(task(ID,"x".repeat(AgendaArchive.MAX_DATA))),pass()));
    }
    @Test public void mergeIsIdempotentNonMutatingAndRejectsConflictingOrDuplicateIds() throws Exception {
        Draft a=task(ID,"محلي"), b=task(ID2,"مستعاد"); b.worker="عامل آخر";
        List<Draft> current=List.of(a), incoming=List.of(b);
        String before=Agenda.encode(current), restored=Agenda.encode(incoming);
        List<Draft> merged=AgendaArchive.merge(current,incoming);
        assertEquals(2,merged.size()); assertEquals(ID,merged.get(0).id); assertEquals(ID2,merged.get(1).id);
        assertEquals("عامل آخر",merged.get(1).worker);
        assertEquals(Agenda.encode(merged),Agenda.encode(AgendaArchive.merge(merged,incoming)));
        rejected(()->AgendaArchive.merge(current,List.of(task(ID,"تعارض"))));
        rejected(()->AgendaArchive.merge(current,List.of(b,b)));
        rejected(()->AgendaArchive.seal(List.of(a,a),pass()));
        merged.get(0).text="نسخة مستقلة"; merged.get(1).worker="تعديل نسخة";
        assertEquals(before,Agenda.encode(current)); assertEquals(restored,Agenda.encode(incoming));
    }
    @Test public void unverifiedRestoredProjectLabelsCannotBeImplicitlyLinked() throws Exception {
        Draft local=task(ID,"محلي"); local.project="مشروع متشابه";
        Draft incoming=task(ID2,"مستعاد"); incoming.project="مشروع متشابه";
        String before=Agenda.encode(List.of(local)), restored=Agenda.encode(List.of(incoming));
        // Opening preserves the exact stored label. Merging cannot resolve project identity.
        assertEquals(incoming.project,AgendaArchive.open(AgendaArchive.seal(List.of(incoming),pass()),pass()).get(0).project);
        rejected(()->AgendaArchive.merge(List.of(local),List.of(incoming)));
        assertEquals(before,Agenda.encode(List.of(local))); assertEquals(restored,Agenda.encode(List.of(incoming)));
        assertEquals("مشروع متشابه",AgendaArchive.merge(List.of(local),List.of(task(ID3,"لا مشروع"))).get(0).project);
    }

    private static Draft malformed(String field, String bad) {
        Draft d=task(ID,"ملاحظة اختبار");
        switch(field) {
            case "text": d.text=bad; break;
            case "worker": d.worker=bad; break;
            case "project": d.project=bad; break;
            default: throw new AssertionError(field);
        }
        return d;
    }
    @Test public void sealRejectsUnpairedSurrogatesInEverySerializedText() throws Exception {
        for(String field:List.of("text","worker","project")) {
            for(String bad:List.of("broken"+(char)0xd800,(char)0xdc00+"broken")) {
                Draft d=malformed(field,bad);
                rejected(()->AgendaArchive.seal(List.of(d),pass()));
                assertEquals(bad,field.equals("text")?d.text:field.equals("worker")?d.worker:d.project);
            }
        }
    }
    @Test public void mergeRejectsMalformedUnicodeOnBothInputsWithoutSubstitution() throws Exception {
        for(String field:List.of("text","worker","project")) {
            for(String bad:List.of("broken"+(char)0xd800,(char)0xdc00+"broken")) {
                Draft d=malformed(field,bad);
                rejected(()->AgendaArchive.merge(List.of(d),List.of(task(ID2,"مهمة سليمة"))));
                rejected(()->AgendaArchive.merge(List.of(task(ID2,"مهمة سليمة")),List.of(d)));
                assertEquals(bad,field.equals("text")?d.text:field.equals("worker")?d.worker:d.project);
            }
        }
    }
    @Test public void validArabicAndSupplementaryEmojiRemainExact() throws Exception {
        Draft d=task(ID,"مهمة عدنية 📚"); d.worker="عامل 👩🏽"; d.project="مشروع 🚀";
        List<Draft> opened=AgendaArchive.open(AgendaArchive.seal(List.of(d),pass()),pass());
        assertEquals(d.text,opened.get(0).text); assertEquals(d.worker,opened.get(0).worker);
        assertEquals(d.project,opened.get(0).project);
        Draft incoming=task(ID2,"ملاحظة 🧪"); incoming.worker="عامل 👩🏽";
        List<Draft> merged=AgendaArchive.merge(List.of(d),List.of(incoming));
        assertEquals(d.project,merged.get(0).project);
        assertEquals(incoming.text,merged.get(1).text); assertEquals(incoming.worker,merged.get(1).worker);
    }
}
