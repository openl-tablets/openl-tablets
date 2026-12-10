package org.openl.rules.webstudio.web.repository.project;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Finds the project templates by category.
 *
 * <p>One resolver serves every request of the application. The templates of a category are read once, the first time
 * they are asked for, even when several requests ask for them at the same time.
 *
 * @author nsamatov.
 */
public abstract class TemplatesResolver {
    protected List<String> categories;
    protected final Map<String, List<String>> templateNamesCache = new ConcurrentHashMap<>();

    public List<String> getCategories() {
        if (categories == null) {
            List<String> categoryList = resolveCategories();
            categories = Collections.unmodifiableList(categoryList);
        }
        return categories;
    }

    public List<String> getTemplates(String category) {
        return templateNamesCache.computeIfAbsent(category,
                key -> Collections.unmodifiableList(resolveTemplates(key)));
    }

    public abstract ProjectFile[] getProjectFiles(String category, String templateName);

    protected abstract List<String> resolveCategories();

    protected abstract List<String> resolveTemplates(String category);
}
