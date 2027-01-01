package com.musaly.nativechat;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.Objects;
import java.util.function.*;
import java.util.regex.Pattern;

/** Only trusted built-in pins may be passed by production adapter. No model parser
 * needed beyond bounded GGUF header validation: exact complete SHA256 identifies
 * the reviewed artifact. Never infer model identity from filename or MIME. */
final class ModelImportCore {
    static final long RESERVE = 512L * 1024 * 1024;
    static final int CHUNK = 64 * 1024;
    enum Status { VERIFIED, CANCELLED, INVALID, NO_SPACE, IO_ERROR, BUSY }
    static final class Pin {
        final String id, sha;
        final long bytes;
        Pin(String id, long bytes, String sha) {
            if (!Pattern.matches("[a-z0-9-]{1,50}",id) || bytes < 24 ||
                    !Pattern.matches("[a-f0-9]{64}",sha)) throw new IllegalArgumentException();
            this.id=id; this.bytes=bytes; this.sha=sha;
        }
        String filename() { return id+"-"+sha+".gguf"; }
    }
    static final Pin FOUR = new Pin("qwen3-4b-q4-k-m",2497280256L,
            "7485fe6f11af29433bc51cab58009521f205840f5b4ae3a32fa7f92e8534fdf5");
    // Optional evaluation candidate; exact GGML-maintainer artifact, not quality approved.
    static final Pin MID = new Pin("qwen3-1p7b-q4-k-m",1282439264L,
            "d2387ca2dbfee2ffabce7120d3770dadca0b293052bc2f0e138fdc940d9bc7b5");
    static final Pin EIGHT = new Pin("qwen3-8b-q4-k-m",5027783488L,
            "d98cdcbd03e17ce47681435b5150e34c1417f50b5c0019dd560e4882c5745785");
    interface Stop { boolean stopped(); }
    static class Cancelled extends IOException {}
    static class Invalid extends IOException {}
    static class NoSpace extends IOException {}
    private static void check(Stop stop) throws Cancelled {
        if(stop.stopped() || Thread.currentThread().isInterrupted()) throw new Cancelled();
    }
    private static String hex(byte[] digest) {
        StringBuilder b = new StringBuilder();
        for(byte x:digest) b.append(String.format(java.util.Locale.ROOT,"%02x",x&255));
        return b.toString();
    }
    private static void validateHeader(byte[] h) throws Invalid {
        if(h[0]!='G'||h[1]!='G'||h[2]!='U'||h[3]!='F'||h[4]!=3||
           h[5]!=0||h[6]!=0||h[7]!=0) throw new Invalid();
    }
    static void copyVerified(InputStream in,OutputStream out,Pin pin,LongSupplier free,
                             Stop stop,LongConsumer progress,long reserve) throws IOException {
        if(reserve<0||free.getAsLong()<Math.addExact(pin.bytes,reserve)) throw new NoSpace();
        MessageDigest md;
        try {md=MessageDigest.getInstance("SHA-256");}
        catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
        byte[] buf=new byte[CHUNK],header=new byte[24];
        long count=0;
        while(count<pin.bytes){
            check(stop);
            int len=in.read(buf,0,(int)Math.min(buf.length,pin.bytes-count));
            check(stop);
            if(len<=0) throw new Invalid();
            if(free.getAsLong()<Math.addExact(reserve,len)) throw new NoSpace();
            if(count<header.length){
                int take=(int)Math.min(len,header.length-count);
                System.arraycopy(buf,0,header,(int)count,take);
                if(count+take==header.length) validateHeader(header);
            }
            out.write(buf,0,len);md.update(buf,0,len);count+=len;progress.accept(count);
        }
        check(stop);
        if(in.read()!=-1 || !pin.sha.equals(hex(md.digest()))) throw new Invalid();
        check(stop);
    }
    /** Private directory owned by app; caller serializes import & inference.
     * Temp file uniquely created within same directory; no fallback non-atomic move.
     * Do not delete existing model or arbitrary stale files. */
    static synchronized Status importModel(InputStream in,Path dir,Pin pin,LongSupplier free,
                                           Stop stop,LongConsumer progress,long reserve) {
        Path temp=null;
        try{
            Path dest;
            // Close the input before commit: a close failure can never be reported
            // as IO_ERROR after the verified destination has already changed.
            try(InputStream source=Objects.requireNonNull(in)){
                check(stop);
                if(!Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(dir)) return Status.INVALID;
                dest=dir.resolve(pin.filename());
                if(Files.isSymbolicLink(dest)||Files.exists(dest,LinkOption.NOFOLLOW_LINKS)&&!Files.isRegularFile(dest,LinkOption.NOFOLLOW_LINKS))
                    return Status.INVALID;
                if(free.getAsLong()<Math.addExact(pin.bytes,reserve)) return Status.NO_SPACE;
                temp=Files.createTempFile(dir,"model-import-",".partial");
                try(FileOutputStream out=new FileOutputStream(temp.toFile())){
                    copyVerified(source,out,pin,free,stop,progress,reserve);
                    out.getFD().sync();
                }
            }
            check(stop);
            Files.move(temp,dest,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            return Status.VERIFIED;
        } catch(Cancelled e){return Status.CANCELLED;}
          catch(Invalid|ArithmeticException e){return Status.INVALID;}
          catch(NoSpace e){return Status.NO_SPACE;}
          catch(Exception e){return Status.IO_ERROR;}
        finally {if(temp!=null) try {Files.deleteIfExists(temp);} catch(IOException ignored){}}
    }
}
