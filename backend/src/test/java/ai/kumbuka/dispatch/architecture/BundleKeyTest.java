/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.architecture;

import ai.kumbuka.dispatch.surface.BundleFile;
import io.quarkus.qute.i18n.MessageBundle;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every key of a bundle under {@code resources/messages} is read by a method
 * of its interface, and every method of the interface has its key (service
 * contract C12.1).
 *
 * <p>The build fails where a method lacks its key, since a {@code @Message}
 * carries no text ({@code MessageBundleTest}); nothing fails where a key lacks
 * its method. Such a key is a text no call can say, and a reader of the file
 * takes it for one the service says: the remains of a call or a rule that
 * left. So both directions are held here, for every bundle the main source
 * declares.
 */
class BundleKeyTest {

    /** The interfaces of the main source that declare a bundle. */
    private static List<Class<?>> bundles() {
        Path root = SourceTree.root("main");
        List<Class<?>> bundles = new ArrayList<>();
        for (Path file : SourceTree.files(root)) {
            if (SourceTree.code(file).contains("@MessageBundle(")) {
                bundles.add(load(SourceTree.fqcn(root, file)));
            }
        }
        return bundles;
    }

    @Test
    void every_key_of_a_bundle_has_its_method_and_every_method_its_key() {
        List<Class<?>> bundles = bundles();
        assertThat(bundles).as("the guard finds the bundles it holds").hasSizeGreaterThan(5);
        List<String> offences = new ArrayList<>();
        for (Class<?> bundle : bundles) {
            String name = bundle.getAnnotation(MessageBundle.class).value();
            offences.addAll(offences(bundle.getSimpleName(), name, messages(bundle),
                BundleFile.read(name).stringPropertyNames()));
        }
        assertThat(offences)
            .as("a key without a method is a text no call can say; remove it with the method "
                + "that read it")
            .isEmpty();
    }

    /** The red state, observed on every build: a key without a method, and a method without a key. */
    @Test
    void the_check_reports_a_key_without_a_method_and_a_method_without_a_key() {
        assertThat(offences("Planted", "planted", Set.of("said", "unsaid"),
                Set.of("said", "left")))
            .as("RED STATE, observed: a key no method reads and a method the file has no key "
                + "for are each reported; the key and method that match are not")
            .containsExactly(
                "planted holds the key left, which no method of Planted reads",
                "Planted.unsaid has no key in planted");
    }

    /**
     * Every way the keys of the file {@code name} and the methods of the
     * interface {@code bundle} differ, each in character order.
     */
    static List<String> offences(String bundle, String name, Set<String> methods,
                                 Set<String> keys) {
        List<String> offences = new ArrayList<>();
        new TreeSet<>(keys).stream().filter(key -> !methods.contains(key))
            .forEach(key -> offences.add(name + " holds the key " + key + ", which no method of "
                + bundle + " reads"));
        new TreeSet<>(methods).stream().filter(method -> !keys.contains(method))
            .forEach(method -> offences.add(bundle + "." + method + " has no key in " + name));
        return offences;
    }

    /**
     * The names of the methods of a bundle interface that state a message:
     * every abstract one, since a bundle takes each as a message whether or
     * not it carries {@code @Message}.
     */
    private static Set<String> messages(Class<?> bundle) {
        Set<String> methods = new TreeSet<>();
        for (Method method : bundle.getDeclaredMethods()) {
            if (Modifier.isAbstract(method.getModifiers())) {
                methods.add(method.getName());
            }
        }
        return methods;
    }

    private static Class<?> load(String name) {
        try {
            return Class.forName(name);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(name + " is not on the test classpath", e);
        }
    }
}
