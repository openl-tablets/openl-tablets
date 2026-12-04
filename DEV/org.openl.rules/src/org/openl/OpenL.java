package org.openl;

import lombok.Getter;
import lombok.Setter;

import org.openl.binding.impl.Binder;
import org.openl.binding.impl.cast.CastFactory;
import org.openl.conf.LibrariesRegistry;
import org.openl.conf.OpenLConfigurationException;
import org.openl.conf.TypeResolver;
import org.openl.rules.lang.xls.Parser;
import org.openl.rules.vm.SimpleRulesVM;

/**
 * This class describes OpenL engine context abstraction that used during compilation process.
 * <p>
 * The class OpenL implements both factory(static) methods for creating OpenL instances and actual OpenL functionality.
 * Each instance of OpenL should be considered as a Language Configuration(LC). You may have as many LCs in your
 * application as you want. Current OpenL architecture allows to have different OpenL configurations in separate class
 * loaders, so they will not interfere with each other. It allows, for example, to have 2 LCs using different SAX or DOM
 * parser implementation.
 * <p>
 *
 * @author snshor
 */
public class OpenL {
    /**
     * The parser configured for this OpenL instance.
     */
    @Getter
    @Setter
    private IOpenParser parser;

    /**
     * The binder configured for this OpenL instance.
     */
    @Getter
    @Setter
    private IOpenBinder binder;

    /**
     * The virtual machine that runs the rules.
     */
    @Getter
    @Setter
    private IOpenVM vm;

    /**
     * Gets instance of <code>OpenL</code> with given name.
     *
     * @return instance of OpenL
     * @throws OpenLConfigurationException
     */
    // Its removal is planned for 7.0.0 (Docs/architecture/legacy-system-map.md).
    @SuppressWarnings("java:S1135")
    public static synchronized OpenL getInstance() {
        // TODO: Do not use this method! Should be removed!

        var librariesRegistry = new LibrariesRegistry();
        var castFactory = new CastFactory();
        castFactory.setMethodFactory(librariesRegistry.asMethodFactory());
        var methodFactory = librariesRegistry.asMethodFactory2();
        var varFactory = librariesRegistry.asVarFactory();
        var typeFactory = new TypeResolver(OpenL.class.getClassLoader());

        var op = new OpenL();
        op.setParser(new Parser());
        op.setBinder(new Binder(methodFactory, castFactory, varFactory, typeFactory, op));
        op.setVm(new SimpleRulesVM());
        return op;
    }
}
