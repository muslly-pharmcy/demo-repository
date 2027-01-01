package com.musaly.secretary;

import java.nio.file.*;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static com.musaly.secretary.ConversationSession.*;

/** Linux test adapter, only synthetic requests. Same app session and native generation. */
public final class Qualification implements ModelProvider {
    final byte[] path;
    final java.lang.reflect.Method generate;
    long ticket;
    String last;
    Qualification(String file)throws Exception{
        path=file.getBytes(UTF_8);
        var type=Class.forName("com.musaly.nativechat.LocalNative");
        var init=type.getDeclaredMethod("init");
        init.setAccessible(true);init.invoke(null);
        generate=type.getDeclaredMethod("generate",byte[].class,byte[][].class,byte[][].class,long.class);
        generate.setAccessible(true);
    }
    public String modelLabel(){return "host cpu";}
    public void stop(){throw new UnsupportedOperationException();}
    public ModelState state(){return ModelState.READY;}
    public Result generateFinal(List<Message> prompt,Cancellation cancel){
        byte[][] roles=prompt.stream().map(m->m.role.name().toLowerCase(Locale.ROOT).getBytes(UTF_8)).toArray(byte[][]::new);
        byte[][] messages=prompt.stream().map(m->m.text.getBytes(UTF_8)).toArray(byte[][]::new);
        try{
            last=new String((byte[])generate.invoke(null,path,roles,messages,++ticket),UTF_8);
            return new Result(Completion.FINAL,last);
        }catch(Exception ex){
            last="ERROR "+ex.getCause();
            return new Result(Completion.FAILED,null);
        }
    }
    public static void main(String[] args)throws Exception{
        Qualification model=new Qualification(args[0]);
        for(String line:Files.readAllLines(Path.of(args[1]))){
            String[] test=line.split("\t");
            var controller=new UnifiedConversationController(model);
            var s=new ConversationSession(controller);
            for(int i=2;i<test.length;i++){
                String user=test[i];controller.start(user);
                long start=System.nanoTime();
                var reply=s.run(s.begin(user));
                System.out.printf("REVIEW %s.%d %dms %s %s => %s%n",test[0],i-1,
                    (System.nanoTime()-start)/1000000,reply.status,model.last.replace("\n"," / "),
                    String.valueOf(reply.text).replace("\n"," / "));
            }
        }
    }
}
