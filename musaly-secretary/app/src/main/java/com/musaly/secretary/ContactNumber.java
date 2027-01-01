package com.musaly.secretary;

/** Validate one user-selected ordinary telephone number. Never interpret dial codes. */
final class ContactNumber {
  static String normalize(String raw) {
    if(raw==null||raw.length()>80)throw new IllegalArgumentException("رقم غير صالح");
    StringBuilder result=new StringBuilder();
    int digits=0;
    for(char c:raw.trim().toCharArray()){
      if(c>='٠'&&c<='٩')c=(char)('0'+c-'٠');
      if(c>='۰'&&c<='۹')c=(char)('0'+c-'۰');
      if(c>='0'&&c<='9'){result.append(c);digits++;}
      else if(c=='+'&&result.length()==0)result.append(c);
      else if(c==' '||c=='-'||c=='('||c==')')continue;
      else throw new IllegalArgumentException("صيغة الرقم غير مدعومة؛ افتح تطبيق جهات الاتصال.");
    }
    if(digits<3||digits>20)throw new IllegalArgumentException("رقم غير صالح");
    return result.toString();
  }
}
