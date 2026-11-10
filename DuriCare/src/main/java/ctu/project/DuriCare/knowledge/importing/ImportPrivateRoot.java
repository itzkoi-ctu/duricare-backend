package ctu.project.DuriCare.knowledge.importing;

import java.io.IOException;
import java.nio.channels.*;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/** Exclusive verified local scratch root. Never follows a document-selected path. */
public final class ImportPrivateRoot implements AutoCloseable {
    private final Path root;
    private final FileChannel channel;
    private final FileLock lock;
    private final String ownerId;
    private final Set<Path> active = ConcurrentHashMap.newKeySet();
    private volatile boolean healthy = true;

    public ImportPrivateRoot(Path configured, Path applicationRoot) {
        FileChannel opened = null;
        FileLock acquired = null;
        try {
            if (!configured.isAbsolute() || configured.toString().startsWith("\\\\") || configured.toString().startsWith("//")) fail();
            root = configured.normalize();
            if (root.getParent() == null || root.startsWith(applicationRoot.toAbsolutePath().normalize())) fail();
            checkParents(root);
            if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) { Files.createDirectory(root); restrict(root, true); }
            verify(root, true);
            if(!Set.of("ntfs","refs","ext4","xfs","tmpfs","overlay","btrfs","zfs").contains(Files.getFileStore(root).type().toLowerCase(Locale.ROOT)))fail();
            Path lockFile = root.resolve(".knowledge-import-owner.lock");
            createPrivate(lockFile);
            opened = FileChannel.open(lockFile, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
            acquired = opened.tryLock();
            if (acquired == null) fail();
            Path id = root.resolve(".knowledge-import-root-id");
            if (!Files.exists(id, LinkOption.NOFOLLOW_LINKS)) { createPrivate(id); Files.writeString(id,UUID.randomUUID().toString()); }
            verify(id,false);
            byte[] content;
            try(var input=Files.newInputStream(id)){content=ImportPolicy.read(input,40,"request_too_large");}
            ownerId=UUID.fromString(new String(content,java.nio.charset.StandardCharsets.UTF_8)).toString();
            channel=opened;lock=acquired;
            sweep();
        } catch (RuntimeException | IOException e) {
            if (acquired!=null) try { acquired.release(); } catch(IOException ignored) { }
            if (opened!=null) try { opened.close(); } catch(IOException ignored) { }
            throw new ImportFailure(503,"import_storage_not_ready");
        }
    }
    private static void fail() { throw new ImportFailure(503,"import_storage_not_ready"); }
    private static void checkParents(Path path) throws IOException {
        for (Path p=path;p!=null;p=p.getParent()) {
            if (Files.exists(p,LinkOption.NOFOLLOW_LINKS)) {
                var a=Files.readAttributes(p,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
                if (a.isSymbolicLink() || a.isOther()) fail();
            }
        }
    }
    private static void restrict(Path path, boolean directory) throws IOException {
        var posix=Files.getFileAttributeView(path,PosixFileAttributeView.class,LinkOption.NOFOLLOW_LINKS);
        if (posix!=null) posix.setPermissions(PosixFilePermissions.fromString(directory?"rwx------":"rw-------"));
        else {
            var acl=Files.getFileAttributeView(path,AclFileAttributeView.class,LinkOption.NOFOLLOW_LINKS);
            if (acl==null) fail();
            var owner=Files.getOwner(path,LinkOption.NOFOLLOW_LINKS);
            var entry=AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(owner)
                    .setPermissions(EnumSet.allOf(AclEntryPermission.class));
            if(directory)entry.setFlags(AclEntryFlag.FILE_INHERIT,AclEntryFlag.DIRECTORY_INHERIT);
            acl.setAcl(List.of(entry.build()));
        }
    }
    private static void verify(Path path, boolean directory) throws IOException {
        var attrs=Files.readAttributes(path,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
        if (attrs.isSymbolicLink() || attrs.isOther() || (directory?!attrs.isDirectory():!attrs.isRegularFile())) fail();
        var lookup=path.getFileSystem().getUserPrincipalLookupService();
        var me=lookup.lookupPrincipalByName(System.getProperty("user.name"));
        var owner=Files.getOwner(path,LinkOption.NOFOLLOW_LINKS);
        if (!owner.equals(me)) fail();
        var posix=Files.getFileAttributeView(path,PosixFileAttributeView.class,LinkOption.NOFOLLOW_LINKS);
        if (posix!=null) {
            if (!posix.readAttributes().permissions().equals(PosixFilePermissions.fromString(directory?"rwx------":"rw-------"))) fail();
        } else {
            var acl=Files.getFileAttributeView(path,AclFileAttributeView.class,LinkOption.NOFOLLOW_LINKS);
            if (acl==null) fail();
            for (var entry:acl.getAcl()) if (entry.type()==AclEntryType.ALLOW && !entry.principal().equals(owner)
                    && !Set.of("NT AUTHORITY\\SYSTEM","BUILTIN\\Administrators").contains(entry.principal().getName())) fail();
        }
    }
    static void createPrivate(Path p) throws IOException {
        if (!Files.exists(p,LinkOption.NOFOLLOW_LINKS)) { Files.createFile(p); restrict(p,false); }
        verify(p,false);
    }
    public void requireHealthy() { if(!healthy) throw new ImportFailure(503,"import_storage_not_ready"); }
    public Task create() {
        requireHealthy();
        Path dir=root.resolve(UUID.randomUUID().toString());active.add(dir);
        try {
            Files.createDirectory(dir);restrict(dir,true);verify(dir,true);
            Path marker=dir.resolve(".owner");createPrivate(marker);Files.writeString(marker,ownerId);
            Path input=dir.resolve("input.bin");createPrivate(input);
            // PDFBox and the JVM truncate these existing private files; they do
            // not create permissive scratch files under a process-wide umask.
            createPrivate(dir.resolve(".pdfbox.cache"));createPrivate(dir.resolve("jvm-error.log"));
            return new Task(dir,input);
        } catch(IOException|RuntimeException e) { healthy=false;throw new ImportFailure(503,"import_storage_not_ready"); }
    }
    public final class Task implements AutoCloseable {
        private final Path dir,input;
        private Process process;
        private boolean deleted;
        private Task(Path dir,Path input){this.dir=dir;this.input=input;}
        public Path directory(){return dir;}
        public Path input(){return input;}
        public void child(Process child){process=child;}
        @Override public void close(){
            if(deleted)return;
            if(process!=null && process.isAlive()){healthy=false;throw new ImportFailure(503,"import_cleanup_failed");}
            deleteOwned(dir);deleted=true;active.remove(dir);
        }
    }
    private void deleteOwned(Path dir) {
        try {
            if (!dir.normalize().getParent().equals(root)) fail();
            verify(dir,true);
            Path marker=dir.resolve(".owner");verify(marker,false);
            try(var in=Files.newInputStream(marker)){if(!new String(ImportPolicy.read(in,40,"request_too_large"),java.nio.charset.StandardCharsets.UTF_8).equals(ownerId)) fail();}
            List<Path> paths;
            try(Stream<Path> walk=Files.walk(dir,64)){paths=new ArrayList<>(walk.limit(4097).toList());}
            if(paths.size()>4096)fail();
            for(Path p:paths){var a=Files.readAttributes(p,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);if(a.isSymbolicLink()||a.isOther()||!p.normalize().startsWith(dir))fail();verify(p,a.isDirectory());}
            paths.sort(Comparator.reverseOrder());
            for(Path p:paths)Files.delete(p);
        } catch(IOException|RuntimeException failure){healthy=false;throw new ImportFailure(503,"import_cleanup_failed");}
    }
    public void sweep(){
        requireHealthy();
        try(var list=Files.list(root)){
            for(Path p:list.filter(x->x.getFileName().toString().matches("[0-9a-f-]{36}")).limit(100).toList()){
                if(!active.contains(p) && Files.exists(p.resolve(".owner"),LinkOption.NOFOLLOW_LINKS))deleteOwned(p);
            }
        }catch(IOException failure){healthy=false;throw new ImportFailure(503,"import_cleanup_failed");}
    }
    @Override public void close() throws IOException {
        healthy=false;
        // Retain exclusive ownership while cleanup is unconfirmed. A second
        // process must not sweep a directory still owned by an in-flight task.
        if(!active.isEmpty())throw new ImportFailure(503,"import_cleanup_failed");
        lock.release();channel.close();
    }
}
