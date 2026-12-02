package nl.michaelmetternich.brxm.markdownimport.rest;

import javax.jcr.Session;

import org.apache.cxf.message.Exchange;
import org.apache.cxf.message.Message;
import org.apache.cxf.phase.PhaseInterceptorChain;

public final class RequestSession {

    private RequestSession() {
    }

    /** The session of the authenticated user of the current request. */
    public static Session current() {
        Message message = PhaseInterceptorChain.getCurrentMessage();
        Exchange exchange = message == null ? null : message.getExchange();
        Session session = exchange == null ? null : exchange.get(Session.class);
        if (session == null) {
            throw new IllegalStateException("No authenticated session on the current request");
        }
        return session;
    }
}
