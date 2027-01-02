package com.musaly.secretary;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.charset.CodingErrorAction;
import java.security.SecureRandom;
import java.security.GeneralSecurityException;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Local encrypted agenda-only archive. No Android file access or persistence in this core. */
final class AgendaArchive {
    private static final byte[] MAGIC = {77,85,83,65,76,89,65,49}; // MUSALYA1
    private static final int SALT=16, NONCE=12, TAG=16, HEADER=MAGIC.length+SALT+NONCE;
    static final int MAX_DATA=1024*1024, MAX_ARCHIVE=HEADER+MAX_DATA+TAG;
    private static final int ITERATIONS=600000, MAX_ROWS=10000;
    private static final SecureRandom RANDOM=new SecureRandom();

    private static void checkPassword(char[] pass) {
        if(pass==null || pass.length<12 || pass.length>256) throw new IllegalArgumentException("passphrase length");
    }
    private static Cipher cipher(int mode,char[] pass,byte[] header) throws GeneralSecurityException {
        checkPassword(pass);
        byte[] salt=Arrays.copyOfRange(header,MAGIC.length,MAGIC.length+SALT);
        byte[] nonce=Arrays.copyOfRange(header,MAGIC.length+SALT,HEADER);
        PBEKeySpec spec=new PBEKeySpec(pass,salt,ITERATIONS,256);
        byte[] key=null;
        try {
            key=SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,nonce));
            cipher.updateAAD(header);
            return cipher;
        } finally {
            spec.clearPassword();
            if(key!=null) Arrays.fill(key,(byte)0);
        }
    }
    /** Historical v2 serialization, before worker and project columns existed.
     *  This is used only for authenticated input validation, never for new exports. */
    private static String encodeLegacyV2(List<Draft> rows) {
        StringBuilder out=new StringBuilder();
        for(Draft d:rows) {
            if(out.length()!=0) out.append('\n');
            out.append(d.id).append('\t').append(d.recorded).append('\t').append(d.urgent)
                .append('\t').append(d.due==null?"":d.due)
                .append('\t').append(d.completed==null?"":d.completed)
                .append('\t').append(d.duration).append('\t').append(d.line());
        }
        return out.toString();
    }
    /** Shared canonical agenda validation for authenticated archives and restore preimages. */
    static List<Draft> validated(String raw) {
        if(raw.getBytes(StandardCharsets.UTF_8).length>MAX_DATA) throw new IllegalArgumentException("archive too large");
        final List<Draft> rows;
        try {
            rows=Agenda.read(raw,"");
        } catch(IndexOutOfBoundsException | java.time.DateTimeException e) {
            throw new IllegalArgumentException("invalid agenda format",e);
        }
        // Canonical equality rejects mixed versions, malformed rows and lossy normalization.
        // v2 has no worker/project; the Agenda decoder supplies only its explicit defaults.
        String current=Agenda.encode(rows);
        String canonical=raw.isEmpty() || raw.startsWith("v3:")?current:encodeLegacyV2(rows);
        if(rows.size()>MAX_ROWS || !canonical.equals(raw) ||
                current.getBytes(StandardCharsets.UTF_8).length>MAX_DATA)
            throw new IllegalArgumentException("invalid agenda format");
        Map<String,String> id=new LinkedHashMap<>();
        for(Draft row:rows) {
            if(row.duration<0 || row.duration>1440 || row.text.isEmpty() ||
                id.put(row.id,Agenda.encode(List.of(row)))!=null) throw new IllegalArgumentException("invalid or repeated row");
        }
        return rows;
    }
    /** Reject malformed UTF-16 before Agenda.encode can replace it during UTF-8 conversion.
     * Valid surrogate pairs, including supplementary Arabic/emoji characters, stay exact. */
    private static void requireValidUnicode(String value) {
        if(value==null) throw new IllegalArgumentException("null agenda text");
        for(int i=0;i<value.length();i++) {
            char c=value.charAt(i);
            if(Character.isHighSurrogate(c)) {
                if(i+1>=value.length() || !Character.isLowSurrogate(value.charAt(i+1)))
                    throw new IllegalArgumentException("invalid agenda text encoding");
                i++;
            } else if(Character.isLowSurrogate(c)) {
                throw new IllegalArgumentException("invalid agenda text encoding");
            }
        }
    }
    private static String encodeChecked(List<Draft> rows) {
        if(rows==null) throw new IllegalArgumentException("missing agenda rows");
        for(Draft row:rows) {
            if(row==null) throw new IllegalArgumentException("missing agenda row");
            requireValidUnicode(row.id);
            requireValidUnicode(row.text);
            requireValidUnicode(row.worker);
            requireValidUnicode(row.project);
        }
        return Agenda.encode(rows);
    }
    static byte[] seal(List<Draft> rows,char[] pass) throws GeneralSecurityException {
        checkPassword(pass);
        String raw=encodeChecked(rows);
        validated(raw);
        byte[] data=raw.getBytes(StandardCharsets.UTF_8);
        byte[] header=new byte[HEADER];
        RANDOM.nextBytes(header);
        System.arraycopy(MAGIC,0,header,0,MAGIC.length);
        try {
            byte[] encrypted=cipher(Cipher.ENCRYPT_MODE,pass,header).doFinal(data);
            return ByteBuffer.allocate(HEADER+encrypted.length).put(header).put(encrypted).array();
        } finally {Arrays.fill(data,(byte)0);}
    }
    static List<Draft> open(byte[] archive,char[] pass) throws GeneralSecurityException {
        checkPassword(pass);
        if(archive==null || archive.length<HEADER+TAG || archive.length>MAX_ARCHIVE ||
            !Arrays.equals(MAGIC,Arrays.copyOf(archive,MAGIC.length))) throw new IllegalArgumentException("invalid archive");
        byte[] header=Arrays.copyOf(archive,HEADER);
        byte[] data=cipher(Cipher.DECRYPT_MODE,pass,header).doFinal(archive,HEADER,archive.length-HEADER);
        try {
            String raw;
            try {
                raw=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                       .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(data)).toString();
            } catch(java.nio.charset.CharacterCodingException e) {throw new IllegalArgumentException("invalid archive encoding");}
            return validated(raw);
        } finally {Arrays.fill(data,(byte)0);}
    }
    /** Returns a non-mutating merge preview. Conflicting IDs fail instead of overwriting either record. */
    static List<Draft> merge(List<Draft> current,List<Draft> restored) {
        List<Draft> first=validated(encodeChecked(current)),second=validated(encodeChecked(restored));
        Map<String,Draft> combined=new LinkedHashMap<>();
        for(Draft d:first) combined.put(d.id,d);
        for(Draft d:second) {
            // Project labels alone do not identify a project in the receiving memory.
            // Keep them in the archive/open result but never silently bind or strip them.
            if(!d.project.isEmpty()) throw new IllegalArgumentException("restored project requires explicit identity review");
            Draft existing=combined.get(d.id);
            if(existing==null) combined.put(d.id,d);
            else if(!Agenda.encode(List.of(existing)).equals(Agenda.encode(List.of(d))))
                throw new IllegalArgumentException("same ID with different record");
        }
        return List.copyOf(validated(Agenda.encode(new ArrayList<>(combined.values()))));
    }
    private AgendaArchive(){}
}
