package com.musaly.secretary;

import java.io.*;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/** Local metadata grouping and bounded copy. No filesystem paths, deletion or network. */
final class FolderOrganizerCore {
    static final int MAX_ENTRIES=200;
    static final long MAX_COPY=32L*1024*1024;
    static String category(String name,String mime){
        String n=name==null?"":name.toLowerCase(Locale.ROOT);
        String m=mime==null?"":mime.toLowerCase(Locale.ROOT);
        if(m.equals("vnd.android.document/directory"))return "مجلدات";
        if(m.startsWith("image/")||n.matches(".*\\.(jpg|jpeg|png|webp|gif|heic)$"))return "صور";
        if(m.startsWith("video/")||n.matches(".*\\.(mp4|mkv|mov|webm)$"))return "فيديو";
        if(m.startsWith("audio/")||n.matches(".*\\.(mp3|wav|m4a|ogg|flac)$"))return "صوت";
        if(m.equals("application/pdf")||n.endsWith(".pdf"))return "PDF";
        if(n.matches(".*\\.(xlsx|xls|csv|ods)$")||m.contains("spreadsheet"))return "جداول";
        if(n.matches(".*\\.(py|js|ts|java|kt|sql|c|cpp|html|css|json)$"))return "برمجة";
        if(n.matches(".*\\.(docx|doc|txt|odt|md|rtf)$")||m.startsWith("text/")||m.contains("wordprocessing"))return "مستندات";
        if(n.matches(".*\\.(zip|7z|rar|tar|gz)$"))return "أرشيف";
        return "أخرى";
    }
    static boolean usableName(String n){
        if(n==null||n.isBlank()||n.length()>150||n.equals(".")||n.equals("..")||n.contains("/")||n.contains("\\"))return false;
        for(int i=0;i<n.length();i++)if(Character.isISOControl(n.charAt(i))||Character.getType(n.charAt(i))==Character.FORMAT)return false;
        return true;
    }
    static boolean canCopy(String name,long count,boolean directory,boolean virtual){
        return usableName(name)&&count>=0&&count<=MAX_COPY&&!directory&&!virtual;
    }
    static byte[] copy(InputStream in,OutputStream out,long expected,BooleanSupplier stop)throws Exception {
        if(expected<0||expected>MAX_COPY||in==null||out==null)throw new IOException("size");
        MessageDigest sha=MessageDigest.getInstance("SHA-256");byte[] b=new byte[16384];long total=0;
        try {
            while(true){
                if(stop.getAsBoolean()||Thread.currentThread().isInterrupted())throw new IOException("cancelled");
                int n=in.read(b);
                if(n<0)break;
                if(n==0||total+n>expected||total+n>MAX_COPY)throw new IOException("source changed");
                out.write(b,0,n);sha.update(b,0,n);total+=n;
            }
            if(total!=expected)throw new IOException("source changed");
            out.flush();return sha.digest();
        }finally{java.util.Arrays.fill(b,(byte)0);}
    }
    static boolean verify(InputStream in,long expected,byte[] hash,BooleanSupplier stop)throws Exception{
        return MessageDigest.isEqual(copy(in,OutputStream.nullOutputStream(),expected,stop),hash);
    }
}