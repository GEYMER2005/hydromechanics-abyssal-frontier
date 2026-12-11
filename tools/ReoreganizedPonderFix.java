import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

class ReoreganizedPonderFix {
    private static final String ORIGINAL_SHA256 =
            "aa61ffca64e4806970730c018715b667d9976d65f39c1b3472a3c058b93f201d";
    private static final String MIXIN = "galena/oreganized/mixin/compat/AirCurrentMixin.class";
    private static final String AIR_CURRENT = "com/simibubi/create/content/kinetics/fan/AirCurrent";
    private static final String CALLBACK = "(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V";

    public static void main(String[] args) throws IOException, NoSuchAlgorithmException {
        if (args.length != 2) {
            throw new IllegalArgumentException("Expected original jar and a new output jar");
        }
        Path inputPath = Path.of(args[0]);
        Path output = Path.of(args[1]);
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(inputPath));
        if (!HexFormat.of().formatHex(digest).equals(ORIGINAL_SHA256)) {
            throw new IOException("Expected the original Reoreganized 1.21.1-4.4.1 jar");
        }
        try (JarFile original = new JarFile(inputPath.toFile())) {
            ZipEntry mixin = original.getJarEntry(MIXIN);
            if (mixin == null) {
                throw new IOException("Missing Reoreganized fan compatibility mixin");
            }
            if (original.stream().anyMatch(entry -> entry.getName().matches("(?i)META-INF/[^/]+\\.(SF|RSA|DSA|EC)"))) {
                throw new IOException("Cannot alter a signed jar");
            }

            byte[] updated;
            try (var input = original.getInputStream(mixin)) {
                updated = patch(input.readAllBytes());
            }
            try (var target = new ZipOutputStream(Files.newOutputStream(output,
                    java.nio.file.StandardOpenOption.CREATE_NEW, java.nio.file.StandardOpenOption.WRITE))) {
                for (var entries = original.entries(); entries.hasMoreElements();) {
                    var entry = entries.nextElement();
                    var copy = new ZipEntry(entry.getName());
                    copy.setTime(entry.getTime());
                    target.putNextEntry(copy);
                    if (entry.getName().equals(MIXIN)) {
                        target.write(updated);
                    } else {
                        try (var input = original.getInputStream(entry)) {
                            input.transferTo(target);
                        }
                    }
                    target.closeEntry();
                }
            }
        }
    }

    private static byte[] patch(byte[] original) throws IOException {
        var reader = new ClassReader(original);
        var writer = new ClassWriter(reader, 0);
        int[] changed = {0};
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor,
                    String signature, String[] exceptions) {
                var method = super.visitMethod(access, name, descriptor, signature, exceptions);
                if (!name.equals("spawnLeadDustClouds") || !descriptor.equals(CALLBACK)) {
                    return method;
                }
                changed[0]++;
                return new MethodVisitor(Opcodes.ASM9, method) {
                    @Override
                    public void visitCode() {
                        super.visitCode();
                        var hasDirection = new Label();
                        super.visitVarInsn(Opcodes.ALOAD, 0);
                        super.visitTypeInsn(Opcodes.CHECKCAST, AIR_CURRENT);
                        super.visitFieldInsn(Opcodes.GETFIELD, AIR_CURRENT, "direction", "Lnet/minecraft/core/Direction;");
                        super.visitJumpInsn(Opcodes.IFNONNULL, hasDirection);
                        super.visitInsn(Opcodes.RETURN);
                        super.visitLabel(hasDirection);
                        super.visitFrame(Opcodes.F_SAME, 0, null, 0, null);
                    }
                };
            }
        }, 0);
        if (changed[0] != 1) {
            throw new IOException("Expected exactly one Reoreganized lead dust callback");
        }
        return writer.toByteArray();
    }
}
