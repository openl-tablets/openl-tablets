package org.openl.rules.security.standalone.dao;

import org.springframework.transaction.annotation.Transactional;

import org.openl.rules.security.standalone.persistence.UserSetting;
import org.openl.rules.security.standalone.persistence.UserSettingId;

public class HibernateUserSettingDao extends BaseHibernateDao<UserSetting> implements UserSettingDao {

    private static final String LOGIN_NAME = "loginName";
    private static final String SETTING_KEY = "settingKey";

    @Override
    @Transactional
    public UserSetting getProperty(String login, String key) {
        return find(login, key);
    }

    @Override
    @Transactional
    public void setProperty(String login, String key, String value) {
        var property = find(login, key);
        if (property == null) {
            property = new UserSetting();
            property.setId(new UserSettingId(login, key));
            property.setSettingValue(value);
            getSession().persist(property);
        } else {
            property.setSettingValue(value);
        }
    }

    @Override
    @Transactional
    public void removeProperty(String login, String key) {
        var session = getSession();
        var cb = session.getCriteriaBuilder();
        var delete = cb.createCriteriaDelete(UserSetting.class);
        var root = delete.from(UserSetting.class);
        delete.where(cb.and(
                cb.equal(root.get("id").get(LOGIN_NAME), login),
                cb.equal(root.get("id").get(SETTING_KEY), key)));
        session.createMutationQuery(delete).executeUpdate();
    }

    private UserSetting find(String login, String key) {
        return getSession().find(UserSetting.class, new UserSettingId(login, key));
    }
}
