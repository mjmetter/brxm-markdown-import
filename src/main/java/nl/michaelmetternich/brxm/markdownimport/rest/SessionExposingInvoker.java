package nl.michaelmetternich.brxm.markdownimport.rest;

import javax.jcr.RepositoryException;
import javax.jcr.Session;

import org.apache.cxf.message.Exchange;
import org.onehippo.repository.jaxrs.AuthorizingRepositoryJaxrsInvoker;

/**
 * brXM's authorizing invoker logs the Basic-auth user in but does not hand the session to the resource.
 * This one keeps it on the CXF exchange, where {@link RequestSession} finds it; the parent still logs the
 * session out when the request is done. Relies on the protected {@code checkAuthorized} hook (brXM 16.1).
 */
public class SessionExposingInvoker extends AuthorizingRepositoryJaxrsInvoker {

    public SessionExposingInvoker(String securedNodePath, String requiredPermission) {
        super(securedNodePath, requiredPermission);
    }

    @Override
    protected void checkAuthorized(Exchange exchange, Object requestParams, Object resourceObject, Session session)
            throws RepositoryException {
        super.checkAuthorized(exchange, requestParams, resourceObject, session);
        exchange.put(Session.class, session);
    }
}
