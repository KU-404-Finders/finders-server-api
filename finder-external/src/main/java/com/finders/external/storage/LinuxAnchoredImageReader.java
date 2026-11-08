package com.finders.external.storage;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.NativeLong;
import com.sun.jna.Platform;
import com.sun.jna.Structure;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;

/** musl/Alpine JDKs may lack SecureDirectoryStream. Use equivalent anchored POSIX reads. */
final class LinuxAnchoredImageReader {
    private static final int O_NONBLOCK = 00004000;
    private static final int O_CLOEXEC = 02000000;
    private static final int AT_EMPTY_PATH = 0x1000;
    private static final int REQUIRED_STATS = 0x201; // STATX_TYPE | STATX_SIZE
    private static final int S_IFMT = 0170000;
    private static final int S_IFREG = 0100000;
    private static final int EINTR = 4;

    private LinuxAnchoredImageReader() { }

    static byte[] read(Path absolutePath, long maxBytes) throws IOException {
        StoredImageValidator.validateLimit(maxBytes);
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        boolean arm64 = arch.equals("aarch64") || arch.equals("arm64");
        boolean x64 = arch.equals("amd64") || arch.equals("x86_64") || arch.equals("x86-64");
        if (!Platform.isLinux() || !(arm64 || x64)) {
            throw new IllegalStateException("이 플랫폼은 안전한 Linux 이미지 읽기를 지원하지 않습니다.");
        }
        // Linux UAPI arch/arm64/include/uapi/asm/fcntl.h overrides the generic x86 flags.
        int directoryFlag = arm64 ? 040000 : 00200000;
        int nofollow = arm64 ? 0100000 : 00400000;
        try {
            LinuxLibC libc = LinuxHolder.LIBC;
            int directory = libc.open("/", directoryFlag | nofollow | O_CLOEXEC);
            if (directory < 0) throw failure("root open");
            try {
                for (int i = 0; i < absolutePath.getNameCount() - 1; i++) {
                    int next = libc.openat(directory, absolutePath.getName(i).toString(),
                            directoryFlag | nofollow | O_CLOEXEC);
                    if (next < 0) throw failure("directory open");
                    libc.close(directory);
                    directory = next;
                }
                int file = libc.openat(directory, absolutePath.getFileName().toString(),
                        nofollow | O_NONBLOCK | O_CLOEXEC);
                if (file < 0) throw failure("file open");
                try {
                    LinuxStatx stat = new LinuxStatx();
                    if (libc.statx(file, "", AT_EMPTY_PATH, REQUIRED_STATS, stat) < 0) throw failure("file statx");
                    if ((stat.mask & REQUIRED_STATS) != REQUIRED_STATS) {
                        throw new IllegalStateException("이미지의 실제 파일 형식과 크기를 확인할 수 없습니다.");
                    }
                    if ((stat.mode & S_IFMT) != S_IFREG || stat.size <= 0 || stat.size > maxBytes) {
                        throw new IllegalArgumentException("이미지가 일반 파일이 아니거나 허용 크기를 초과합니다.");
                    }
                    ByteArrayOutputStream output = new ByteArrayOutputStream((int) stat.size);
                    byte[] chunk = new byte[8192];
                    while (output.size() <= maxBytes) {
                        int requested = (int) Math.min(chunk.length, maxBytes + 1 - output.size());
                        long count = libc.read(file, chunk, new NativeLong(requested)).longValue();
                        if (count < 0) {
                            if (Native.getLastError() == EINTR) continue;
                            throw failure("file read");
                        }
                        if (count == 0) break;
                        output.write(chunk, 0, (int) count);
                    }
                    if (output.size() == 0 || output.size() > maxBytes) {
                        throw new IllegalArgumentException("이미지가 비어 있거나 허용된 크기를 초과합니다.");
                    }
                    return output.toByteArray();
                } finally {
                    libc.close(file);
                }
            } finally {
                libc.close(directory);
            }
        } catch (LinkageError e) {
            throw new IllegalStateException("Linux 안전한 파일 읽기 라이브러리 또는 statx를 사용할 수 없습니다.", e);
        }
    }

    private static IOException failure(String operation) {
        return new IOException("Secure image " + operation + " failed (errno=" + Native.getLastError() + ")");
    }

    private static final class LinuxHolder {
        static final LinuxLibC LIBC = Native.load("c", LinuxLibC.class);
    }

    public interface LinuxLibC extends Library {
        int open(String path, int flags);
        int openat(int directory, String name, int flags);
        int statx(int file, String emptyPath, int flags, int mask, LinuxStatx result);
        NativeLong read(int file, byte[] buffer, NativeLong count);
        int close(int file);
    }

    // Linux UAPI statx is exactly 256 bytes on both supported architectures. Only the first
    // 64 bytes are interpreted; the tail includes timestamps and reserved/future fields.
    @Structure.FieldOrder({"mask", "blockSize", "attributes", "links", "uid", "gid", "mode", "spare",
            "inode", "size", "blocks", "attributesMask", "tail"})
    public static class LinuxStatx extends Structure {
        public int mask;
        public int blockSize;
        public long attributes;
        public int links;
        public int uid;
        public int gid;
        public short mode;
        public short spare;
        public long inode;
        public long size;
        public long blocks;
        public long attributesMask;
        public byte[] tail = new byte[192];
    }
}
