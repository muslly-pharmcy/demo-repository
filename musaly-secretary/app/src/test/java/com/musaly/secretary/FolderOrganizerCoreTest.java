package com.musaly.secretary;
import org.junit.Test;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import static org.junit.Assert.*;

public class FolderOrganizerCoreTest {
    @Test public void deterministicCategories(){
        assertEquals("صور",FolderOrganizerCore.category("a.jpg","image/jpeg"));
        assertEquals("PDF",FolderOrganizerCore.category("a.pdf","application/octet-stream"));
        assertEquals("جداول",FolderOrganizerCore.category("items.csv","text/plain"));
        assertEquals("برمجة",FolderOrganizerCore.category("script.py","text/plain"));
        assertEquals("مجلدات",FolderOrganizerCore.category("a","vnd.android.document/directory"));
    }
    @Test public void rejectUnusableNamesAndNonRegularFiles(){
        assertFalse(FolderOrganizerCore.usableName("../item"));
        assertFalse(FolderOrganizerCore.usableName("x\\y"));
        assertFalse(FolderOrganizerCore.usableName("a\u202Eb"));
        assertFalse(FolderOrganizerCore.canCopy("a",-1,false,false));
        assertFalse(FolderOrganizerCore.canCopy("a",FolderOrganizerCore.MAX_COPY+1,false,false));
        assertFalse(FolderOrganizerCore.canCopy("a",5,true,false));
        assertFalse(FolderOrganizerCore.canCopy("a",5,false,true));
        assertTrue(FolderOrganizerCore.canCopy("ملف.pdf",0,false,false));
    }
    @Test public void copiesAndVerifiesExactBytes()throws Exception{
        byte[] src="synthetic-file-only".getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream dst=new ByteArrayOutputStream();
        byte[] hash=FolderOrganizerCore.copy(new ByteArrayInputStream(src),dst,src.length,()->false);
        assertArrayEquals(src,dst.toByteArray());
        assertArrayEquals(MessageDigest.getInstance("SHA-256").digest(src),hash);
        assertTrue(FolderOrganizerCore.verify(new ByteArrayInputStream(dst.toByteArray()),src.length,hash,()->false));
        byte[] bad=src.clone();bad[0]^=1;
        assertFalse(FolderOrganizerCore.verify(new ByteArrayInputStream(bad),src.length,hash,()->false));
    }
    @Test public void refusesSizeChangeAndCancellation()throws Exception{
        for(long size:new long[]{2,4,FolderOrganizerCore.MAX_COPY+1}){
            ByteArrayOutputStream dst=new ByteArrayOutputStream();
            assertThrows(IOException.class,()->FolderOrganizerCore.copy(new ByteArrayInputStream(new byte[3]),dst,size,()->false));
        }
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        assertThrows(IOException.class,()->FolderOrganizerCore.copy(new ByteArrayInputStream(new byte[3]),out,3,()->true));
        assertEquals(0,out.size());
    }
}