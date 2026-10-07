package com.finders.external.storage;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.NativeLong;
import com.sun.jna.Platform;
import com.sun.jna.Structure;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;

/** macOS's JDK has no SecureDirectoryStream. Match its semantics with native directory FDs. */
final class MacAnchoredImageReader {
    // Darwin SDK bsd/sys/fcntl.h. These are macOS constants, never used on another OS.
    private static final int O_RDONLY = 0;
    private static final int O_NONBLOCK = 0x00000004;
    private static final int O_NOFOLLOW = 0x00000100;
    private static final int O_DIRECTORY = 0x00100000;
    private static final int O_CLOEXEC = 0x01000000;
    private static final int S_IFMT = 0170000;
    private static final int S_IFREG = 0100000;
    private static final int EINTR = 4;

    private MacAnchoredImageReader() { }

    static byte[] read(Path absolutePath, long maxBytes) throws IOException {
        if (!Platform.isMac() || Native.LONG_SIZE != 8) {
            throw new IllegalStateException("안전한 저장소 읽기는 Linux와 64비트 macOS에서 지원됩니다.");
        }
        StoredImageValidator.validateLimit(maxBytes);
        try {
            DarwinLibC libc = DarwinHolder.LIBC;
            int directory = libc.open("/", O_RDONLY | O_DIRECTORY | O_NOFOLLOW | O_CLOEXEC);
            if (directory < 0) throw failure("root open");
            try {
                for (int i = 0; i < absolutePath.getNameCount() - 1; i++) {
                    int next = libc.openat(directory, absolutePath.getName(i).toString(),
                            O_RDONLY | O_DIRECTORY | O_NOFOLLOW | O_CLOEXEC);
                    if (next < 0) throw failure("directory open");
                    libc.close(directory);
                    directory = next;
                }
                int file = libc.openat(directory, absolutePath.getFileName().toString(),
                        O_RDONLY | O_NOFOLLOW | O_NONBLOCK | O_CLOEXEC);
                if (file < 0) throw failure("file open");
                try {
                    DarwinStat64 stat = new DarwinStat64();
                    if (libc.fstat64(file, stat) < 0) throw failure("file stat");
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
            // Never replace an unavailable native safety mechanism with a path-based read.
            throw new IllegalStateException("macOS 안전한 파일 읽기 라이브러리를 로드할 수 없습니다.", e);
        }
    }

    private static IOException failure(String operation) {
        return new IOException("Secure image " + operation + " failed (errno=" + Native.getLastError() + ")");
    }

    private static final class DarwinHolder {
        static final DarwinLibC LIBC = Native.load("System", DarwinLibC.class);
    }

    public interface DarwinLibC extends Library {
        int open(String path, int flags);
        int openat(int directory, String name, int flags);
        int fstat64(int file, DarwinStat64 result);
        NativeLong read(int file, byte[] buffer, NativeLong count);
        int close(int file);
    }

    // The 64-bit Darwin stat64 ABI from Apple bsd/sys/stat.h (__DARWIN_STRUCT_STAT64).
    // Four timespec fields comprise eight 64-bit longs; JNA inserts native alignment padding.
    @Structure.FieldOrder({"device", "mode", "links", "inode", "uid", "gid", "rdevice", "times",
            "size", "blocks", "blockSize", "flags", "generation", "spare", "qspare"})
    public static class DarwinStat64 extends Structure {
        public int device;
        public short mode;
        public short links;
        public long inode;
        public int uid;
        public int gid;
        public int rdevice;
        public long[] times = new long[8];
        public long size;
        public long blocks;
        public int blockSize;
        public int flags;
        public int generation;
        public int spare;
        public long[] qspare = new long[2];
    }
}
