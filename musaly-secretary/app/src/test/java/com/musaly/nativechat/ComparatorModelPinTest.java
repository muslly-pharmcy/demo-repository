package com.musaly.nativechat;

import org.junit.Test;
import static org.junit.Assert.*;

public class ComparatorModelPinTest{
 @Test public void comparatorIsExactAndSeparate(){
    assertEquals(1282439264L,ModelImportCore.MID.bytes);
    assertEquals("d2387ca2dbfee2ffabce7120d3770dadca0b293052bc2f0e138fdc940d9bc7b5",ModelImportCore.MID.sha);
    assertEquals("qwen3-1p7b-q4-k-m-"+ModelImportCore.MID.sha+".gguf",ModelImportCore.MID.filename());
    assertNotEquals(ModelImportCore.FOUR.filename(),ModelImportCore.MID.filename());
    assertNotEquals(OfflineEngine.LIGHT.filename(),ModelImportCore.MID.filename());
 }
 @Test public void userFourBPinUnchanged(){
    assertEquals(2497280256L,ModelImportCore.FOUR.bytes);
    assertEquals("7485fe6f11af29433bc51cab58009521f205840f5b4ae3a32fa7f92e8534fdf5",ModelImportCore.FOUR.sha);
 }
}
