package org.openl.rules.webstudio.web.admin;

import jakarta.validation.constraints.NotBlank;

import com.fasterxml.jackson.annotation.JsonView;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

import org.openl.config.PropertiesHolder;
import org.openl.rules.repository.RepositoryMode;
import org.openl.studio.settings.converter.SettingPropertyName;
import org.openl.util.StringUtils;

@Schema(allOf = RepositorySettings.class)
public class CommonRepositorySettings extends RepositorySettings {

    private static final String URI_PATH_SUFFIX = ".uri";
    private static final String LOGIN_PATH_SUFFIX = ".login";
    private static final String PASSWORD_PATH_SUFFIX = ".password";

    @Parameter(description = "Login")
    @SettingPropertyName(suffix = LOGIN_PATH_SUFFIX)
    @JsonView(Views.Base.class)
    @Getter
    @Setter
    private String login;

    @Parameter(description = "Password")
    @SettingPropertyName(suffix = PASSWORD_PATH_SUFFIX, secret = true)
    @JsonView(Views.Base.class)
    @Getter
    @Setter
    private String password;

    @Parameter(description = "URL")
    @SettingPropertyName(suffix = URI_PATH_SUFFIX)
    @JsonView(Views.Base.class)
    @NotBlank(message = "URL is required")
    @Getter
    private String uri;

    @Parameter(description = "Secure connection")
    @JsonView(Views.Base.class)
    @Getter
    @Setter
    private boolean secure;

    private final String uriPath;
    private final String loginPath;
    private final String passwordPath;

    public CommonRepositorySettings(PropertiesHolder properties, String configPrefix, RepositoryMode repositoryMode) {
        super(properties, configPrefix, repositoryMode);
        uriPath = configPrefix + URI_PATH_SUFFIX;
        loginPath = configPrefix + LOGIN_PATH_SUFFIX;
        passwordPath = configPrefix + PASSWORD_PATH_SUFFIX;
        loadProperties(properties);
    }

    private void loadProperties(PropertiesHolder properties) {
        uri = properties.getProperty(uriPath);
        login = properties.getProperty(loginPath);
        password = properties.getProperty(passwordPath);

        secure = StringUtils.isNotEmpty(getLogin());
    }

    public void setUri(String uri) {
        this.uri = StringUtils.trimToEmpty(uri);
    }

    @Override
    protected void store(PropertiesHolder propertiesHolder) {
        super.store(propertiesHolder);
        propertiesHolder.setProperty(uriPath, uri);

        if (!isSecure()) {
            propertiesHolder.setProperty(loginPath, "");
            propertiesHolder.setProperty(passwordPath, "");
        } else {
            if (StringUtils.isNotEmpty(password)) {
                propertiesHolder.setProperty(loginPath, getLogin());
                propertiesHolder.setProperty(passwordPath, getPassword());
            }
        }
    }

    @Override
    protected void revert(PropertiesHolder properties) {
        super.revert(properties);

        properties.revertProperties(uriPath, loginPath, passwordPath);
        loadProperties(properties);
    }

}
