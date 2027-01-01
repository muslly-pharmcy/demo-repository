package com.musaly.secretary;

import java.nio.file.*;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Actual compiled JNI bridge, synthetic prompts only. No numeric proxy score. */
public final class Trial {
    public static void main(String[] args) throws Exception {
        var bridge=Class.forName("com.musaly.nativechat.LocalNative");
        var init=bridge.getDeclaredMethod("init");
        init.setAccessible(true); init.invoke(null);
        var generate=bridge.getDeclaredMethod("generate",byte[].class,byte[][].class,byte[][].class,long.class);
        generate.setAccessible(true);
        long ticket=0;
        for(String line:Files.readAllLines(Path.of(args[1]))) {
            String[] test=line.split("\t");
            var messages=new ArrayList<String>();
            messages.add(PlanProtocol.RULES);
            for(int i=2;i<test.length;i++){
                messages.add(test[i]);
                byte[][] roles=new byte[messages.size()][];
                for(int j=0;j<roles.length;j++)roles[j]=(j==0?"system":j%2==1?"user":"assistant").getBytes(UTF_8);
                byte[][] input=messages.stream().map(s->s.getBytes(UTF_8)).toArray(byte[][]::new);
                long t=System.nanoTime();
                String result;
                try {
                    result=new String((byte[])generate.invoke(null,args[0].getBytes(UTF_8),roles,input,++ticket),UTF_8);
                } catch(java.lang.reflect.InvocationTargetException e) {result="ERROR "+e.getCause().getMessage();}
                System.out.printf("TRIAL %s.%d %dms %s%n",test[0],i-1,(System.nanoTime()-t)/1000000,result.replace("\n"," / "));
                messages.add(result);
            }
        }
    }
}
