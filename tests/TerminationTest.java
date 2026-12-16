import org.hush.messenger.message.*;
import java.util.UUID;
public class TerminationTest {
    public static void main(String[] args)throws Exception{
        String a="a".repeat(64),b="b".repeat(64),id=UUID.randomUUID().toString(),other=UUID.randomUUID().toString();
        String key=Termination.key(a,id);
        if(key.length()!=64||!key.equals(Termination.key(a,id))||key.equals(Termination.key(b,id))||key.equals(Termination.key(a,other)))throw new AssertionError("Termination scope");
        if(Termination.permitted(false,null,true)||Termination.permitted(false,Retention.off(),true)||Termination.permitted(false,new Retention(60,false,false),true)||Termination.permitted(false,new Retention(60,false,true),false)||!Termination.permitted(false,new Retention(60,false,true),true)||!Termination.permitted(true,null,false))throw new AssertionError("Remote authorization");
        try{Termination.key("bad",id);throw new AssertionError("Invalid pin accepted");}catch(IllegalArgumentException expected){}
        System.out.println("Termination scope and shared authorization checks passed");
    }
}
