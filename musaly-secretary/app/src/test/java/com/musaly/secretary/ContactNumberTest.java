package com.musaly.secretary;
import org.junit.Test;
import static org.junit.Assert.*;
public class ContactNumberTest {
 @Test public void preservesInternationalNumber(){assertEquals("+967777123456",ContactNumber.normalize("+967 (777) 123-456"));}
 @Test public void normalizesArabicDigits(){assertEquals("+967777123456",ContactNumber.normalize("+٩٦٧ ٧٧٧ ١٢٣٤٥٦"));}
 @Test public void normalizesPersianDigits(){assertEquals("12345",ContactNumber.normalize("۱۲۳۴۵"));}
 private void reject(String raw){try{ContactNumber.normalize(raw);fail("accepted invalid number");}catch(IllegalArgumentException ok){}}
 @Test public void rejectsDialControlCodes(){for(String n:new String[]{"*123#","123,456","123;456","tel:123","123+456","123\n456"})reject(n);}
 @Test public void rejectsEmptyOrUnreasonable(){for(String n:new String[]{null,"","+","12","123456789012345678901","ABC","++123"})reject(n);}
}
