package org.openl.rules.rest.acl.resolver;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.core.MethodParameter;
import org.springframework.security.acls.domain.GrantedAuthoritySid;
import org.springframework.security.acls.domain.PrincipalSid;
import org.springframework.security.acls.model.Sid;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/**
 * A custom {@link HandlerMethodArgumentResolver} to resolve {@link Sid} arguments
 * in controller methods. The resolver determines whether the SID is a {@link PrincipalSid}
 * or a {@link GrantedAuthoritySid} based on request parameters.
 */
@NullMarked
public class AclSidArgumentResolver implements HandlerMethodArgumentResolver {

    private static final String PARAM_SID = "sid";
    private static final String PARAM_PRINCIPAL = "principal";

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return Sid.class.equals(parameter.getParameterType());
    }

    @Override
    public @Nullable Object resolveArgument(MethodParameter parameter,
                                  @Nullable ModelAndViewContainer mavContainer,
                                  NativeWebRequest webRequest,
                                  @Nullable WebDataBinderFactory binderFactory) {
        var sid = getSid(webRequest);
        if (sid == null) {
            return null;
        }
        return isPrincipal(webRequest)
                ? new PrincipalSid(sid)
                : new GrantedAuthoritySid(sid);
    }

    private @Nullable String getSid(NativeWebRequest webRequest) {
        return webRequest.getParameter(PARAM_SID);
    }

    private boolean isPrincipal(NativeWebRequest webRequest) {
        return Boolean.parseBoolean(webRequest.getParameter(PARAM_PRINCIPAL));
    }
}
