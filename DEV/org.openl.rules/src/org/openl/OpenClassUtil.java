package org.openl;

import org.openl.classloader.ClassLoaderUtils;
import org.openl.rules.convertor.ObjectToDataConvertorFactory;
import org.openl.rules.convertor.String2DataConvertorFactory;
import org.openl.types.java.JavaOpenClassCache;

public final class OpenClassUtil {

    private OpenClassUtil() {
    }

    public static void release(CompiledOpenClass compiledOpenClass) {
        if (compiledOpenClass != null) {
            releaseClassLoader(compiledOpenClass.getClassLoader());
        }
    }

    public static void releaseClassLoader(ClassLoader classloader) {
        if (classloader != null) {
            JavaOpenClassCache.getInstance().resetClassloader(classloader);
            String2DataConvertorFactory.unregisterClassLoader(classloader);
            ObjectToDataConvertorFactory.unregisterClassLoader(classloader);
            ClassLoaderUtils.close(classloader);
        }
    }
}
