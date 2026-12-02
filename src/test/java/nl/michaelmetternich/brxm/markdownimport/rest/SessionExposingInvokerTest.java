package nl.michaelmetternich.brxm.markdownimport.rest;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.security.AccessControlException;

import javax.jcr.Session;

import org.apache.cxf.message.Exchange;
import org.junit.jupiter.api.Test;

class SessionExposingInvokerTest {

    private final SessionExposingInvoker invoker = new SessionExposingInvoker("/content/documents", "hippo:author");

    @Test
    void storesSessionOnExchangeAfterAuthorization() throws Exception {
        Session session = mock(Session.class);
        Exchange exchange = mock(Exchange.class);
        invoker.checkAuthorized(exchange, null, null, session);
        verify(session).checkPermission("/content/documents", "hippo:author");
        verify(exchange).put(Session.class, session);
    }

    @Test
    void doesNotStoreSessionWhenPermissionDenied() throws Exception {
        Session session = mock(Session.class);
        Exchange exchange = mock(Exchange.class);
        doThrow(new AccessControlException("denied")).when(session).checkPermission(any(), any());
        assertThrows(AccessControlException.class, () -> invoker.checkAuthorized(exchange, null, null, session));
        verify(exchange, never()).put(any(Class.class), any());
    }
}
