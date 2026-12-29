package com.musaly.nativechat;

import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.security.MessageDigest;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/** Resolve only built-in immutable model identity. No arbitrary paths or URIs.
 * Caller owns exclusive importer+generator coordination and app-private directory.
 * Rehash on each generation before loading; no trust in a previous cached stamp. */
final class VerifiedModelFile {
    private VerifiedModelFile(){}
    enum Status { VERIFIED, CANCELLED, MISSING_OR_INVALID, IO_ERROR }
    static Status verify(Path dir,ModelImportCore.Pin pin,BooleanSupplier stop){
        try{
            if(stop.getAsBoolean())return Status.CANCELLED;
            if(!Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS)||Files.isSymbolicLink(dir)||!dir.toRealPath().equals(dir))return Status.MISSING_OR_INVALID;
            Path path=dir.resolve(pin.filename());
            BasicFileAttributes before=Files.readAttributes(path,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
            if(!before.isRegularFile()||before.size()!=pin.bytes)return Status.MISSING_OR_INVALID;
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            long count=0;
            try(InputStream in=Files.newInputStream(path,LinkOption.NOFOLLOW_LINKS)){
                byte[] b=new byte[64*1024];
                while(count<pin.bytes){
                    if(stop.getAsBoolean())return Status.CANCELLED;
                    int n=in.read(b,0,(int)Math.min(b.length,pin.bytes-count));
                    if(n<=0)return Status.MISSING_OR_INVALID;
                    digest.update(b,0,n);count+=n;
                }
                if(stop.getAsBoolean())return Status.CANCELLED;
                if(in.read()!=-1)return Status.MISSING_OR_INVALID;
            }
            BasicFileAttributes after=Files.readAttributes(path,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
            if(!after.isRegularFile()||after.size()!=count||!before.lastModifiedTime().equals(after.lastModifiedTime())||
               !Objects.equals(before.fileKey(),after.fileKey()))return Status.MISSING_OR_INVALID;
            StringBuilder hex=new StringBuilder();
            for(byte b:digest.digest())hex.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
            if(stop.getAsBoolean())return Status.CANCELLED;
            return pin.sha.equals(hex.toString())?Status.VERIFIED:Status.MISSING_OR_INVALID;
        }catch(NoSuchFileException e){return Status.MISSING_OR_INVALID;}
         catch(Exception e){return Status.IO_ERROR;}
    }
}
