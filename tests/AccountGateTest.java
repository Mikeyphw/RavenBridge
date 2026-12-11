package io.github.mikeyphw.ravenbridge.module;

import io.github.mikeyphw.ravenbridge.ChatRequest;

public final class AccountGateTest {
    private static int checks;
    private static void check(boolean b) { checks++; if (!b) throw new AssertionError("check " + checks); }
    public static void main(String[] args) {
        long t=1000, deadline=t+ChatRequest.TTL;
        ChatRequest first=ChatRequest.create("123","456",t), second=ChatRequest.create("999","456",t);
        Object activity=new Object(), s1=new Object(), s2=new Object();
        AccountGate.Snapshot a=new AccountGate.Snapshot(activity,s1,"123"), b=new AccountGate.Snapshot(activity,s2,"999");
        AccountGate.Snapshot replacement=new AccountGate.Snapshot(activity,new Object(),"123");
        AccountGate.Snapshot otherActivity=new AccountGate.Snapshot(new Object(),s1,"123");
        AccountGate.Snapshot invalid=new AccountGate.Snapshot(activity,s1,"00123");
        AccountGate g=new AccountGate();
        check(g.inspect(a,t)==AccountGate.State.EMPTY);check(!g.offer(null,t));
        check(!g.offer(first,t-1));check(g.offer(first,t));check(!g.offer(second,t));
        check(g.inspect(b,t)==AccountGate.State.WAITING_ACCOUNT);check(g.begin(b,t)==null);
        check(g.inspect(null,t)==AccountGate.State.SESSION_UNAVAILABLE);check(g.begin(null,t)==null);
        check(g.inspect(invalid,t)==AccountGate.State.SESSION_UNAVAILABLE);check(g.waiting(t));
        g.lostForeground();check(g.waiting(t));check(g.inspect(a,t+50)==AccountGate.State.READY);
        AccountGate.Approval p=g.begin(a,t+50);check(p!=null);check(p.request==first);
        check(!p.claim(a,t+50));check(!g.waiting(t+50));check(!g.offer(second,t+50));
        check(g.reviewValid(a,t+50));check(!g.reviewValid(replacement,t+50));
        check(!g.reviewValid(otherActivity,t+50));check(!g.reviewValid(b,t+50));
        check(g.take(p,replacement,t+50)==null);check(!p.claim(replacement,t+50));check(g.inspect(a,t+50)==AccountGate.State.EMPTY);
        check(g.offer(first,t+50));p=g.begin(a,t+50);g.lostForeground();check(g.take(p,a,t+50)==null);check(!p.claim(a,t+50));
        check(g.offer(first,t+50));p=g.begin(a,t+50);g.cancel(p);check(g.take(p,a,t+50)==null);
        check(g.offer(first,t+50));p=g.begin(a,t+50);check(g.take(p,a,t+50)==p);check(p.claim(a,t+50));
        check(!p.claim(a,t+50));check(g.take(p,a,t+50)==null);check(p.matches(a,t+50));check(!p.matches(replacement,t+50));
        check(!p.matches(b,t+50));check(!p.matches(otherActivity,t+50));check(!p.matches(null,t+50));
        check(!p.matches(a,deadline+1));check(g.offer(second,t+50));check(g.inspect(a,t+50)==AccountGate.State.WAITING_ACCOUNT);
        check(g.inspect(b,deadline)==AccountGate.State.READY);p=g.begin(b,deadline);check(p!=null);check(g.take(p,b,deadline+1)==null);
        check(!p.claim(b,deadline+1));check(g.inspect(b,deadline+1)==AccountGate.State.EMPTY);
        check(!g.offer(first,deadline+1));check(g.offer(first,t+50));check(g.inspect(b,deadline+1)==AccountGate.State.EMPTY);
        check(!g.waiting(deadline+1));check(g.begin(a,deadline+1)==null);
        // An old dialog's dismissal must not clear a different review.
        check(g.offer(first,t+50));AccountGate.Approval old=g.begin(a,t+50);g.cancel(old);
        check(g.offer(second,t+50));p=g.begin(b,t+50);g.cancel(old);check(g.reviewValid(b,t+50));
        check(g.take(old,b,t+50)==null);check(g.take(p,b,t+50)==p);check(!p.claim(a,t+50));check(!p.claim(b,t+50));
        System.out.println("AccountGate: "+checks+" assertions PASS");
    }
}
