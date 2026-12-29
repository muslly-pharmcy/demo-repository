package com.musaly.nativechat;
import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.util.HexFormat;
final class CloseThrowsTest{
 static int n;static void ok(boolean b){if(!b)throw new AssertionError();n++;}
 public static void main(String[]args)throws Exception{
    Path dir=Files.createTempDirectory("close-fixture-").toRealPath();
    byte[] content=new byte[64];content[0]='G';content[1]='G';content[2]='U';content[3]='F';content[4]=3;
    var pin=new ModelImportCore.Pin("fixture",content.length,HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content)));
    Path dest=dir.resolve(pin.filename());
    class Bad extends ByteArrayInputStream{Bad(){super(content);}@Override public void close()throws IOException{throw new IOException("synthetic");}}
    try{
        ok(ModelImportCore.importModel(new Bad(),dir,pin,()->1000,()->false,x->{},16)==ModelImportCore.Status.IO_ERROR);
        ok(!Files.exists(dest));
        Files.write(dest,content);Files.setLastModifiedTime(dest,FileTime.fromMillis(1700000000000L));
        FileTime original=Files.getLastModifiedTime(dest);
        Object inode=Files.readAttributes(dest,java.nio.file.attribute.BasicFileAttributes.class).fileKey();
        ok(ModelImportCore.importModel(new Bad(),dir,pin,()->1000,()->false,x->{},16)==ModelImportCore.Status.IO_ERROR);
        ok(Files.getLastModifiedTime(dest).equals(original));
        ok(java.util.Objects.equals(inode,Files.readAttributes(dest,java.nio.file.attribute.BasicFileAttributes.class).fileKey()));
        ok(java.util.Arrays.equals(Files.readAllBytes(dest),content));
        try(var files=Files.list(dir)){ok(files.count()==1);}
        ok(ModelImportCore.importModel(new ByteArrayInputStream(content),dir,pin,()->1000,()->false,x->{},16)==ModelImportCore.Status.VERIFIED);
        System.out.println(n+" CloseThrows transaction checks passed");
    }finally{Files.deleteIfExists(dest);Files.delete(dir);}
 }
}
