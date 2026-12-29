package com.musaly.nativechat;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

public final class LocalSmoke {
    static byte[] bytes(String s) { return s.getBytes(StandardCharsets.UTF_8); }
    public static void main(String[] args) throws Exception {
        Path source=Path.of(args[0]), dir=Files.createTempDirectory("qwen-check-").toRealPath();
        ModelImportCore.Pin pin=new ModelImportCore.Pin("qwen3-06b-q8",639446688L,
            "9465e63a22add5354d9bb4b99e90117043c7124007664907259bd16d043bb031");
        if(ModelImportCore.importModel(Files.newInputStream(source),dir,pin,
            dir.toFile()::getUsableSpace,()->false,n->{},ModelImportCore.RESERVE)!=ModelImportCore.Status.VERIFIED)
            throw new IOException("import failed");
        if(ModelImportCore.importModel(new ByteArrayInputStream(new byte[42]),dir,pin,
            dir.toFile()::getUsableSpace,()->false,n->{},ModelImportCore.RESERVE)!=ModelImportCore.Status.INVALID)
            throw new IOException("bad model accepted");
        if(VerifiedModelFile.verify(dir,pin,()->false)!=VerifiedModelFile.Status.VERIFIED)
            throw new IOException("verified model did not survive replacement attempt");
        System.out.println("PASS import, reject invalid replacement, verify again");
        LocalNative.init();
        byte[] path=bytes(dir.resolve(pin.filename()).toString());
        byte[][] roles={bytes("system"),bytes("user")};
        byte[][] messages={Files.readAllBytes(Path.of(args[1])),bytes("اقترح مهمة واحدة لترتيب المكتب في عشر دقائق. أجب بجملة عربية واحدة.")};
        LocalNative.cancel(1);
        try {
            LocalNative.generate(path,roles,messages,1);
            throw new AssertionError("cancelled ticket accepted");
        } catch (IllegalStateException expected) {
            if (!"CANCELLED_OR_TIMEOUT".equals(expected.getMessage())) throw expected;
        }
        System.out.println("PASS pre-cancelled ticket");
        byte[] reply=LocalNative.generate(path,roles,messages,2);
        String text=StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(reply)).toString();
        if (text.codePoints().filter(c->c>=0x621 && c<=0x64a).count()<4 || text.length()>2400)
            throw new AssertionError("no usable Arabic draft");
        System.out.println("PASS complete synthetic Arabic generation, chars="+text.length());
        Files.delete(dir.resolve(pin.filename()));
        Files.delete(dir);
    }
}
