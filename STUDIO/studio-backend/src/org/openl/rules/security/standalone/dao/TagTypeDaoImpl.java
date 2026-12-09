package org.openl.rules.security.standalone.dao;

import java.util.List;
import java.util.Locale;

import org.springframework.transaction.annotation.Transactional;

import org.openl.rules.security.standalone.persistence.TagType;

public class TagTypeDaoImpl extends BaseHibernateDao<TagType> implements TagTypeDao {
    @Override
    public TagType getById(Long id) {
        return getSession().get(TagType.class, id);
    }

    @Override
    @Transactional
    public TagType getByName(final String name) {
        var builder = getSession().getCriteriaBuilder();
        var criteria = builder.createQuery(TagType.class);
        var u = criteria.from(TagType.class);
        // Case insensitive
        criteria.select(u).where(builder.equal(builder.lower(u.get("name")), name.toLowerCase(Locale.ROOT))).distinct(true);
        List<TagType> results = getSession().createQuery(criteria).getResultList();
        return results.isEmpty() ? null : results.getFirst();
    }

    @Override
    @Transactional
    public List<TagType> getAll() {
        var builder = getSession().getCriteriaBuilder();
        var criteria = builder.createQuery(TagType.class);
        var root = criteria.from(TagType.class);
        // Nulls last: a type that has no place yet goes after the ordered ones on every database.
        criteria.select(root).orderBy(builder.asc(root.get("displayOrder"), false),
                builder.asc(builder.upper(root.get("name"))));
        return getSession().createQuery(criteria).getResultList();
    }

    @Override
    public boolean deleteById(Long id) {
        return deleteBy(TagType.class, "id", id) > 0;
    }
}
