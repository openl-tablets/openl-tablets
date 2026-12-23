package org.openl.grammar.bexgrammar;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.commons.CodeSizeEvaluator;

/**
 * Checks that the JVM can compile every method of the lexer and of the parser that JavaCC generates.
 *
 * <p>HotSpot only interprets a method of more than 8 000 bytes of bytecode ({@code -XX:HugeMethodLimit}), which made
 * the lexer the slowest part of a compilation of rules. {@code LexerSplitter} of the {@code grammar} folder keeps
 * the lexer below the limit: this test fails when a new token or a new version of JavaCC brings a method above it.
 *
 * @author Yury Molchan
 */
class CompilableByJitTest {

    private static final int HUGE_METHOD_LIMIT = 8000;

    @ParameterizedTest
    @ValueSource(classes = {BExGrammarTokenManager.class, BExGrammar.class})
    void everyMethodIsSmallEnoughToBeCompiled(Class<?> generated) throws IOException {
        List<String> huge = new ArrayList<>();
        try (var bytecode = generated.getResourceAsStream(generated.getSimpleName() + ".class")) {
            new ClassReader(bytecode).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(int access,
                                                 String name,
                                                 String descriptor,
                                                 String signature,
                                                 String[] exceptions) {
                    return new CodeSizeEvaluator(null) {
                        @Override
                        public void visitEnd() {
                            if (getMaxSize() >= HUGE_METHOD_LIMIT) {
                                huge.add("%s takes up to %d bytes".formatted(name, getMaxSize()));
                            }
                        }
                    };
                }
            }, 0);
        }
        assertEquals(List.of(), huge);
    }
}
