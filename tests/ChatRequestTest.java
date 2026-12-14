package io.github.mikeyphw.ravenbridge;

public final class ChatRequestTest {
    private static int checks;
    private static void check(boolean b) { checks++; if (!b) throw new AssertionError("check " + checks); }
    public static void main(String[] args) {
        long t=1000; String n="a".repeat(32), a="1234", thread="123456789012345678901234567890123456";
        ChatRequest req=ChatRequest.parse(a,thread,n,t,t);
        check(req!=null); check(thread.equals(req.thread)); check(req.matches(a,t));
        check(!req.matches("1235",t)); check(!req.matches(null,t)); check(!req.fresh(t-1));
        check(req.fresh(t+ChatRequest.TTL)); check(!req.fresh(t+ChatRequest.TTL+1));
        for(String bad:new String[]{null,"","0","01"," 123","1&foo=2","-1","1/2","1e2","１２３","1".repeat(129)})
            check(ChatRequest.parse(a,bad,n,t,t)==null);
        check(ChatRequest.parse("1".repeat(33),thread,n,t,t)==null);
        check(ChatRequest.parse(a,thread,"A".repeat(32),t,t)==null);
        check(ChatRequest.parse(a,thread,n,-1,t)==null);
        check(ChatRequest.parse(a,thread,n,Long.MAX_VALUE,Long.MAX_VALUE)==null);
        ChatRequest.ReplayGate gate=new ChatRequest.ReplayGate();
        check(gate.admit(req,t)); check(!gate.admit(req,t)); check(!gate.admit(null,t));
        for(int i=0;i<63;i++) check(gate.admit(ChatRequest.create(a,thread,t),t));
        check(!gate.admit(ChatRequest.create(a,thread,t),t));
        check(!gate.admit(req,t+ChatRequest.TTL+1));
        check(gate.admit(ChatRequest.create(a,thread,t+ChatRequest.TTL+1),t+ChatRequest.TTL+1));
        check(ChatRequest.create(a,thread,t)!=null);
        check(!ChatRequest.create(a,thread,t).nonce.equals(ChatRequest.create(a,thread,t).nonce));
        String msg="340282366920938463463374607431768211455";
        ChatRequest mr=ChatRequest.createMessage(a,thread,msg,t);
        check(mr!=null); check(msg.equals(mr.message)); check(req.message==null);check(mr.matches(a,t));
        check(ChatRequest.parseMessage(a,thread,msg,n,t,t)!=null);
        for(String bad:new String[]{null,"","0","01"," 123","local-123","mid.$x","123\n","1".repeat(129)}) {
            check(ChatRequest.createMessage(a,thread,bad,t)==null);
            check(ChatRequest.parseMessage(a,thread,bad,n,t,t)==null);
        }
        check(ChatRequest.parseMessage(a,thread,msg,n,t,t+ChatRequest.TTL+1)==null);
        check(ChatRequest.parseMessage("999",thread,msg,n,t,t).matches("999",t));
        check(!ChatRequest.parseMessage("999",thread,msg,n,t,t).matches(a,t));
        ChatRequest handoff=ChatRequest.createMediaHandoff(a,thread,msg,t);
        check(handoff!=null && handoff.mediaHandoff && msg.equals(handoff.message));
        check(ChatRequest.MEDIA_HANDOFF_ACTION.equals(handoff.broadcastAction()));
        check(!mr.mediaHandoff && ChatRequest.ACTION.equals(mr.broadcastAction()));
        check(!req.mediaHandoff && ChatRequest.ACTION.equals(req.broadcastAction()));
        for(String bad:new String[]{null,"","0","01"," 123","local-123","mid.$x","123\n","1".repeat(129)}) {
            check(ChatRequest.createMediaHandoff(a,thread,bad,t)==null);
            check(ChatRequest.parseMediaHandoff(a,thread,bad,n,t,t)==null);
        }
        check(ChatRequest.parseMediaHandoff(a,thread,msg,n,t,t+ChatRequest.TTL+1)==null);
        check(ChatRequest.parseMediaHandoff(a,thread,msg,n,t,t-1)==null);
        check(ChatRequest.parseMediaHandoff("0",thread,msg,n,t,t)==null);
        check(ChatRequest.parseMediaHandoff(a,"local-thread",msg,n,t,t)==null);
        ChatRequest.ReplayGate mediaGate=new ChatRequest.ReplayGate();
        check(mediaGate.admit(ChatRequest.parseMediaHandoff(a,thread,msg,n,t,t),t));
        check(!mediaGate.admit(ChatRequest.parseMessage(a,thread,msg,n,t,t),t));
        check(!mediaGate.admit(ChatRequest.parse(a,thread,n,t,t),t));
        ChatRequest replay = ChatRequest.createReplayHandoff(a,thread,msg,t);
        ChatRequest composer = ChatRequest.createComposerHandoff(a,thread,t);
        check(replay != null && replay.replayHandoff && replay.itemHandoff() && !replay.mediaHandoff && !replay.composerHandoff);
        check(composer != null && composer.composerHandoff && !composer.itemHandoff() && composer.message == null);
        check(ChatRequest.REPLAY_HANDOFF_ACTION.equals(replay.broadcastAction()));
        check(ChatRequest.COMPOSER_HANDOFF_ACTION.equals(composer.broadcastAction()));
        check(!replay.broadcastAction().equals(handoff.broadcastAction()));
        check(!composer.broadcastAction().equals(req.broadcastAction()));
        for(String bad:new String[]{null,"","0","01","local-1","mid.$x","1".repeat(129)}) {
            check(ChatRequest.createReplayHandoff(a,thread,bad,t)==null);
            check(ChatRequest.parseReplayHandoff(a,thread,bad,n,t,t)==null);
            check(ChatRequest.createComposerHandoff(a,bad,t)==null);
        }
        check(ChatRequest.parseReplayHandoff(a,thread,msg,n,t,t+ChatRequest.TTL+1)==null);
        check(ChatRequest.parseComposerHandoff(a,thread,n,t,t+ChatRequest.TTL+1)==null);
        check(ChatRequest.parseComposerHandoff(a,thread,n,t,t-1)==null);
        check(!ChatRequest.parseComposerHandoff(a,thread,n,t,t).matches("999",t));
        check(!mediaGate.admit(ChatRequest.parseReplayHandoff(a,thread,msg,n,t,t),t));
        check(!mediaGate.admit(ChatRequest.parseComposerHandoff(a,thread,n,t,t),t));
        System.out.println("ChatRequest: " + checks + " assertions PASS");
    }
}
