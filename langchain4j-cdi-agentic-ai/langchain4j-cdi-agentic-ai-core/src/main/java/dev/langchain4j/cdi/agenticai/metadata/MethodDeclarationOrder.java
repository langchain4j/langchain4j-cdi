package dev.langchain4j.cdi.agenticai.metadata;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Gives the methods of a class in the order the source declares them.
 *
 * <p>{@link Class#getDeclaredMethods()} promises no order, and HotSpot returns neither the declaration order nor the
 * same order from one run to the next. The class file does keep the declaration order, so it is read from there. When
 * the class file cannot be read or understood, the caller is told that the order is not known.
 */
final class MethodDeclarationOrder {

    private static final Logger LOGGER = Logger.getLogger(MethodDeclarationOrder.class.getName());

    private static final int MAGIC = 0xCAFEBABE;

    private MethodDeclarationOrder() {}

    /**
     * The methods a class declares.
     *
     * @param methods the methods, synthetic ones included
     * @param inDeclarationOrder whether the methods are in declaration order; when {@code false} they are in the order
     *     reflection returned them, which means nothing
     */
    record Declared(List<Method> methods, boolean inDeclarationOrder) {}

    /**
     * @param type a class
     * @return the methods the class declares, in declaration order when the class file can be read
     */
    static Declared declaredMethods(Class<?> type) {
        return order(type, type.getDeclaredMethods());
    }

    /**
     * @param type a class
     * @param methods the methods the class declares, in any order
     * @return the methods, in declaration order when the class file can be read
     */
    static Declared order(Class<?> type, Method[] methods) {
        Map<String, Integer> positions = positions(type);
        if (positions.isEmpty()) {
            return new Declared(List.of(methods), false);
        }
        List<Method> ordered = new ArrayList<>(Arrays.asList(methods));
        // The sort is stable: methods the class file does not list keep the order they came in, at the end
        ordered.sort(Comparator.comparingInt(method -> positions.getOrDefault(key(method), Integer.MAX_VALUE)));
        return new Declared(ordered, true);
    }

    private static String key(Method method) {
        return method.getName()
                + MethodType.methodType(method.getReturnType(), method.getParameterTypes())
                        .toMethodDescriptorString();
    }

    /** @return the position of each method in the class file, by name and descriptor; empty when it cannot be read */
    private static Map<String, Integer> positions(Class<?> type) {
        String binaryName = type.getName();
        String resource = binaryName.substring(binaryName.lastIndexOf('.') + 1) + ".class";
        try (InputStream stream = type.getResourceAsStream(resource)) {
            if (stream == null) {
                LOGGER.log(
                        Level.FINE, "No class file found for {0}: the order of its methods is not known", binaryName);
                return Map.of();
            }
            return readPositions(new DataInputStream(new BufferedInputStream(stream)));
        } catch (IOException | RuntimeException e) {
            LOGGER.log(
                    Level.FINE,
                    "The class file of " + binaryName + " could not be read: the order of its methods is not known",
                    e);
            return Map.of();
        }
    }

    /** Reads the class file down to its method table, see the Java Virtual Machine Specification, chapter 4. */
    private static Map<String, Integer> readPositions(DataInputStream in) throws IOException {
        if (in.readInt() != MAGIC) {
            throw new IOException("Not a class file");
        }
        in.readUnsignedShort(); // minor version
        in.readUnsignedShort(); // major version
        String[] utf8 = readConstantPool(in);
        in.readUnsignedShort(); // access flags
        in.readUnsignedShort(); // this class
        in.readUnsignedShort(); // super class
        in.skipNBytes(2L * in.readUnsignedShort()); // interfaces
        int fieldCount = in.readUnsignedShort();
        for (int i = 0; i < fieldCount; i++) {
            in.skipNBytes(6); // access flags, name, descriptor
            skipAttributes(in);
        }
        int methodCount = in.readUnsignedShort();
        Map<String, Integer> positions = new HashMap<>();
        for (int i = 0; i < methodCount; i++) {
            in.readUnsignedShort(); // access flags
            String name = utf8[in.readUnsignedShort()];
            String descriptor = utf8[in.readUnsignedShort()];
            skipAttributes(in);
            positions.put(name + descriptor, i);
        }
        return positions;
    }

    /** @return the UTF-8 constants by constant pool index; the entries of the other kinds are {@code null} */
    private static String[] readConstantPool(DataInputStream in) throws IOException {
        int count = in.readUnsignedShort();
        String[] utf8 = new String[count];
        for (int i = 1; i < count; i++) {
            int tag = in.readUnsignedByte();
            switch (tag) {
                case 1 -> utf8[i] = in.readUTF(); // Utf8
                case 3, 4 -> in.skipNBytes(4); // Integer, Float
                case 5, 6 -> {
                    in.skipNBytes(8); // Long, Double: they take two entries
                    i++;
                }
                case 7, 8, 16, 19, 20 -> in.skipNBytes(2); // Class, String, MethodType, Module, Package
                case 9, 10, 11, 12, 17, 18 -> in.skipNBytes(4); // *ref, NameAndType, Dynamic, InvokeDynamic
                case 15 -> in.skipNBytes(3); // MethodHandle
                default -> throw new IOException("Unknown constant pool tag " + tag);
            }
        }
        return utf8;
    }

    private static void skipAttributes(DataInputStream in) throws IOException {
        int count = in.readUnsignedShort();
        for (int i = 0; i < count; i++) {
            in.readUnsignedShort(); // name
            in.skipNBytes(in.readInt() & 0xFFFFFFFFL);
        }
    }
}
