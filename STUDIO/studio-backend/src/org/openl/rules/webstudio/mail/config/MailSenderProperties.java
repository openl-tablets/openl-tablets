package org.openl.rules.webstudio.mail.config;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import org.openl.util.StringUtils;

@RequiredArgsConstructor
@Getter
public class MailSenderProperties {

    private final String url;
    private final String user;
    private final String password;

    public boolean isValidEmailSettings() {
        return StringUtils.isNotBlank(url) && StringUtils.isNotBlank(user) && StringUtils.isNotBlank(password);
    }
}
