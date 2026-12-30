package dev.langchain4j.cdi.agenticai.metadata;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class MethodDeclarationOrderTest {

    /** Names chosen so that neither the alphabetical order nor its reverse is the declaration order. */
    @SuppressWarnings("unused")
    static class Shuffled {
        private static final long WIDE_CONSTANT = 123_456_789_012L;
        private static final double OTHER_WIDE_CONSTANT = 1.5d;
        private final Runnable lambda = () -> {};

        void papa() {}

        String alpha(String text) {
            return text + WIDE_CONSTANT + OTHER_WIDE_CONSTANT;
        }

        void zulu() {}

        int alpha(int number) {
            return number;
        }

        static void kilo() {}

        private void bravo() {}

        public void yankee() {}
    }

    @Test
    void theMethodsComeInTheOrderTheSourceDeclaresThem() {
        List<String> declared = MethodDeclarationOrder.declaredMethods(Shuffled.class).methods().stream()
                .filter(method -> !method.isSynthetic())
                .map(method -> method.getName()
                        + List.of(method.getParameterTypes()).stream()
                                .map(Class::getSimpleName)
                                .toList())
                .toList();

        assertThat(declared)
                .containsExactly("papa[]", "alpha[String]", "zulu[]", "alpha[int]", "kilo[]", "bravo[]", "yankee[]");
    }

    /**
     * The order reflection returns the methods in changes from one JVM to the next, and can happen to be the
     * declaration order. So the methods are handed over in orders that are certainly not it.
     */
    @Test
    void theDeclarationOrderDoesNotDependOnTheOrderTheMethodsComeIn() {
        List<Method> expected =
                MethodDeclarationOrder.declaredMethods(Shuffled.class).methods();
        List<Method> reversed = new ArrayList<>(expected);
        Collections.reverse(reversed);

        assertThat(MethodDeclarationOrder.order(Shuffled.class, reversed.toArray(Method[]::new))
                        .methods())
                .containsExactlyElementsOf(expected);
        Random random = new Random(42);
        for (int i = 0; i < 20; i++) {
            List<Method> shuffled = new ArrayList<>(expected);
            Collections.shuffle(shuffled, random);
            assertThat(MethodDeclarationOrder.order(Shuffled.class, shuffled.toArray(Method[]::new))
                            .methods())
                    .containsExactlyElementsOf(expected);
        }
    }

    @Test
    void everyDeclaredMethodIsReturnedOnce() {
        assertThat(MethodDeclarationOrder.declaredMethods(Shuffled.class).inDeclarationOrder())
                .isTrue();
        assertThat(MethodDeclarationOrder.declaredMethods(Shuffled.class).methods())
                .containsExactlyInAnyOrder(Shuffled.class.getDeclaredMethods());
    }

    @Test
    void theOrderOfAClassWithoutClassFileIsNotKnown() {
        Class<?> generated = Proxy.newProxyInstance(
                        getClass().getClassLoader(), new Class<?>[] {Runnable.class}, (proxy, method, args) -> null)
                .getClass();

        MethodDeclarationOrder.Declared declared = MethodDeclarationOrder.declaredMethods(generated);

        assertThat(declared.inDeclarationOrder()).isFalse();
        assertThat(declared.methods()).containsExactlyInAnyOrder(generated.getDeclaredMethods());
    }
}
