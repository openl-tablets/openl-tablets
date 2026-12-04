package org.openl.rules.security.standalone.persistence;

import java.io.Serializable;
import java.util.Objects;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import lombok.Setter;

@Embeddable
@Setter
public class UserSettingId implements Serializable {
    private String loginName;
    private String settingKey;

    public UserSettingId() {
    }

    public UserSettingId(String loginName, String settingKey) {
        this.loginName = loginName;
        this.settingKey = settingKey;
    }

    @Column(name = "loginName", nullable = false, length = 50)
    public String getLoginName() {
        return loginName;
    }

    @Column(name = "settingKey", nullable = false, length = 64)
    public String getSettingKey() {
        return settingKey;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof UserSettingId that)) {
            return false;
        }
        return loginName.equals(that.loginName) && settingKey.equals(that.settingKey);
    }

    @Override
    public int hashCode() {
        return Objects.hash(loginName, settingKey);
    }
}
