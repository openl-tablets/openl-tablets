package org.openl.rules.security.standalone.persistence;

import java.io.Serializable;
import java.util.Objects;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import lombok.Setter;

/**
 * This class contains user setting.
 */
@Entity
@Table(name = "OpenL_UserSettings")
@Setter
public class UserSetting implements Serializable {
    private UserSettingId id;
    private String settingValue;

    @EmbeddedId
    public UserSettingId getId() {
        return id;
    }

    @Column(name = "settingValue", nullable = false, length = 16)
    public String getSettingValue() {
        return settingValue;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof UserSetting that)) {
            return false;
        }
        return Objects.equals(id, that.id) && Objects.equals(settingValue, that.settingValue);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, settingValue);
    }
}
