package com.musaly.secretary;

import java.util.*;
import java.text.Normalizer;

/** Strict parser for fixed trusted extraction contract ONLY. Nothing is saved or executed. */
final class HybridProposal {
    enum Kind { CLARIFY, PLAN, DRAFT }
    enum Worker { SELF, FIRST, SECOND }
    static final class Task {final String title;final int minutes;final boolean required;final Worker worker;
        Task(String t,int m,boolean r,Worker w){title=t;minutes=m;required=r;worker=w;}}
    static final class Offset {final Worker worker;final int after;Offset(Worker w,int a){worker=w;after=a;}}
    final Kind kind;final String question,draft;final int window;final List<Task> tasks;final List<Offset> workers;
    private HybridProposal(Kind k,String q,String d,int w,List<Task> t,List<Offset> wo){kind=k;question=q;draft=d;window=w;tasks=List.copyOf(t);workers=List.copyOf(wo);}
    static Optional<HybridProposal> parse(String raw){
        if(raw==null||raw.length()>4000)return Optional.empty();
        try{
            P p=new P(raw);p.sep('{');p.key("kind");String ks=p.str(12);if(!Set.of("clarify","plan","draft").contains(ks))return Optional.empty();Kind k=Kind.valueOf(ks.toUpperCase(Locale.ROOT));
            p.sep(',');p.key("question");String q=p.str(400);
            p.sep(',');p.key("draft");String d=p.str(700);
            p.sep(',');p.key("window");int w=p.number(0,1440);
            p.sep(',');p.key("tasks");p.sep('[');List<Task> t=new ArrayList<>();
            if(!p.take(']')){
                do{
                    if(t.size()==12)throw new IllegalArgumentException();
                    p.sep('{');p.key("title");String title=p.str(120);
                    p.sep(',');p.key("minutes");int m=p.number(1,1440);
                    p.sep(',');p.key("required");boolean r=p.bool();
                    p.sep(',');p.key("worker");Worker worker=p.worker();p.sep('}');
                    t.add(new Task(title,m,r,worker));
                }while(p.take(','));
                p.sep(']');
            }
            p.sep(',');p.key("workers");p.sep('[');List<Offset> wo=new ArrayList<>();
            if(!p.take(']')){
                do{
                    if(wo.size()==2)throw new IllegalArgumentException();
                    p.sep('{');p.key("worker");Worker worker=p.worker();p.sep(',');p.key("after");int a=p.number(0,1439);p.sep('}');
                    wo.add(new Offset(worker,a));
                }while(p.take(','));
                p.sep(']');
            }
            p.sep('}');p.ws();if(p.i!=raw.length())return Optional.empty();
            if(k!=Kind.PLAN){
                if(w!=0||!t.isEmpty()||!wo.isEmpty())return Optional.empty();
                if(k==Kind.CLARIFY?(q.isBlank()||!d.isEmpty()):(!q.isEmpty()||d.isBlank()))return Optional.empty();
            }else{
                if(!q.isEmpty()||!d.isEmpty()||w==0||t.isEmpty()||wo.isEmpty())return Optional.empty();
                Set<Worker> roster=EnumSet.noneOf(Worker.class);
                for(Offset x:wo)if(x.after>=w||!roster.add(x.worker))return Optional.empty();
                if(!roster.equals(EnumSet.of(Worker.SELF))&&!roster.equals(EnumSet.of(Worker.FIRST,Worker.SECOND)))return Optional.empty();
                Set<String> titles=new HashSet<>();
                for(Task x:t)if(x.title.isBlank()||!roster.contains(x.worker)||!titles.add(normalized(x.title)))return Optional.empty();
            }
            return Optional.of(new HybridProposal(k,q,d,w,t,wo));
        }catch(RuntimeException e){return Optional.empty();}
    }
    private static String normalized(String s){
        String n=Normalizer.normalize(s,Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        for(int i=0;i<10;i++){n=n.replace((char)('٠'+i),(char)('0'+i)).replace((char)('۰'+i),(char)('0'+i));}
        return n
          .replaceAll("[ً-ْٰـ]","").replaceAll("[أإآ]","ا").replace('ة','ه').replace('ى','ي').trim().replaceAll("\\s+"," ");
    }
    private static final class P{
        final String s;int i;
        P(String s){this.s=s;}
        void ws(){while(i<s.length()&&" \r\n\t".indexOf(s.charAt(i))>=0)i++;}
        boolean take(char c){ws();if(i<s.length()&&s.charAt(i)==c){i++;return true;}return false;}
        void sep(char c){if(!take(c))throw new IllegalArgumentException();}
        void key(String k){if(!str(20).equals(k))throw new IllegalArgumentException();sep(':');}
        String str(int max){
            sep('"');StringBuilder b=new StringBuilder();
            while(i<s.length()){
                char c=s.charAt(i++);
                if(c=='"'){
                    for(int j=0;j<b.length();j++){char x=b.charAt(j);if(Character.isHighSurrogate(x)){if(++j>=b.length()||!Character.isLowSurrogate(b.charAt(j)))throw new IllegalArgumentException();}else if(Character.isLowSurrogate(x))throw new IllegalArgumentException();}
                    String result=b.toString();
                    if(result.contains("<|")||result.contains("<think")||result.contains("</think")||result.contains("<analysis"))throw new IllegalArgumentException();
                    return result;
                }
                if(c=='\\'){
                    if(i>=s.length())throw new IllegalArgumentException();c=s.charAt(i++);
                    if(c=='u'){if(i+4>s.length()||!s.substring(i,i+4).matches("[0-9a-fA-F]{4}"))throw new IllegalArgumentException();c=(char)Integer.parseInt(s.substring(i,i+4),16);i+=4;}
                    else if(c!='"'&&c!='\\'&&c!='/')throw new IllegalArgumentException();
                }
                if(c<32||b.length()>=max)throw new IllegalArgumentException();
                b.append(c);
            }throw new IllegalArgumentException();
        }
        int number(int lo,int hi){ws();int start=i;while(i<s.length()&&s.charAt(i)>='0'&&s.charAt(i)<='9'&&i-start<4)i++;
            if(start==i||(i-start>1&&s.charAt(start)=='0'))throw new IllegalArgumentException();
            int n=Integer.parseInt(s.substring(start,i));if(n<lo||n>hi)throw new IllegalArgumentException();return n;}
        boolean bool(){ws();if(s.startsWith("true",i)){i+=4;return true;}if(s.startsWith("false",i)){i+=5;return false;}throw new IllegalArgumentException();}
        Worker worker(){String w=str(8);if(!Set.of("self","first","second").contains(w))throw new IllegalArgumentException();return Worker.valueOf(w.toUpperCase(Locale.ROOT));}
    }
}
