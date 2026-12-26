package com.group_finity.mascot.shop;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Safely installs a downloaded mascot zip into {@code img/}. A mascot zip is untrusted input, so:
 * paths that escape the extraction folder are refused (zip-slip), executables and scripts are
 * skipped, entry count and real (not declared) unpacked size are capped, and nothing lands in
 * {@code img/} until the whole archive has extracted cleanly and every target name is free.
 * Existing mascots are never overwritten (that would wipe their memory.json).
 */
public final class MascotPackage
{
    static final int  MAX_ENTRIES     = 5000;
    static final long MAX_TOTAL_BYTES = 600L * 1024 * 1024;
    static final long MAX_ENTRY_BYTES = 150L * 1024 * 1024;

    /** Things a mascot never needs and a malicious zip would love to plant. */
    private static final Set<String> BANNED_EXT = new HashSet<>( java.util.Arrays.asList(
        "exe", "dll", "bat", "cmd", "com", "scr", "msi", "jar", "ps1", "psm1", "vbs", "vbe", "wsf", "wsh",
        "lnk", "hta", "cpl", "reg", "sh", "pif", "jse", "msc", "appx", "apk" ) );
    private static final Set<String> RESERVED = new HashSet<>( java.util.Arrays.asList(
        "con", "prn", "aux", "nul", "com1", "com2", "com3", "com4", "com5", "com6", "com7", "com8", "com9",
        "lpt1", "lpt2", "lpt3", "lpt4", "lpt5", "lpt6", "lpt7", "lpt8", "lpt9", "unused" ) );

    private MascotPackage() { }

    /** A safe image-set folder name, or null if nothing usable is left. */
    public static String sanitizeName( final String raw )
    {
        if( raw == null ) return null;
        String s = raw.replaceAll( "[^A-Za-z0-9 _().'-]", "" ).trim();
        while( s.endsWith( "." ) || s.endsWith( " " ) ) s = s.substring( 0, s.length() - 1 );
        if( s.isEmpty() || s.length() > 60 || s.startsWith( "." ) ) return null;
        if( RESERVED.contains( s.toLowerCase( Locale.ROOT ) ) ) return null;
        return s;
    }

    /**
     * Installs every mascot found in {@code zip} under {@code imgDir}.
     *
     * @param fallbackName folder name to use when the zip has {@code conf/} at its top level
     * @return the installed image-set names
     * @throws IOException with a user-readable message when the zip is refused
     */
    public static List<String> installZip( final Path zip, final Path imgDir, final String fallbackName ) throws IOException
    {
        Files.createDirectories( imgDir );
        final Path tmp = Files.createTempDirectory( imgDir, ".shop-" );   // dot-prefixed: the chooser ignores it
        try
        {
            if (Files.isDirectory(zip)) copyFolder(zip, tmp);
            else extract( zip, tmp );
            final List<Path> roots = findMascotRoots( tmp );
            if( roots.isEmpty() )
                throw new IOException( "This zip doesn't contain a mascot (no manifest.json, conf/actions.xml or img/<name>/shime1.png found)." );

            final List<String> names = new ArrayList<>();
            List<Path> staged = new ArrayList<>();
            Set<String> unique = new HashSet<>();
            for( final Path r : roots )
            {
                if (jsonRoot(r)) {
                    Path converted = Files.createTempDirectory(tmp, ".converted-");
                    String title = LegacyPack.convert(r, converted);
                    if (!unique.add(title.toLowerCase(Locale.ROOT)) || Files.exists(imgDir.resolve(title)))
                        throw new IOException("A mascot named " + title + " already exists.");
                    names.add(title);
                    staged.add(converted);
                    continue;
                }
                staged.add(r);
                // Loose frames directly inside img/ have no folder name of their own.
                final boolean unnamed = r.equals( tmp ) || r.getFileName().toString().equalsIgnoreCase( "img" );
                final String n = sanitizeName( unnamed ? fallbackName : r.getFileName().toString() );
                if( n == null ) throw new IOException( "The mascot folder has no usable name." );
                if( !unique.add(n.toLowerCase(Locale.ROOT)) ) throw new IOException( "The zip contains two mascots named " + n + "." );
                if( Files.exists( imgDir.resolve( n ) ) )
                    throw new IOException( n + " is already installed. Remove its folder from img/ first (this keeps your memory.json safe until you decide)." );
                names.add( n );
            }
            for( int k = 0; k < roots.size(); k++ )
                if (!jsonRoot(roots.get(k))) gatherSounds( tmp, roots.get( k ), names.get( k ), names );
            for( int k = 0; k < roots.size(); k++ )
                moveInto( staged.get( k ), imgDir.resolve( names.get( k ) ), tmp );
            return names;
        }
        finally
        {
            deleteTree( tmp );
        }
    }

    /**
     * Shimeji-ee zips keep sounds in a {@code sound/} folder beside {@code img/}. Copy them into the
     * mascot's own {@code sound/} folder, which the loader searches, so packs can't clobber each other.
     * Accepts {@code sound/x.wav} (shared) and {@code sound/<mascot>/x.wav}. The mascot's own files win.
     */
    private static void gatherSounds( final Path tmp, final Path root, final String name, final List<String> all )
        throws IOException
    {
        if( root.equals( tmp ) ) return;   // everything, sound/ included, already moves with it
        final Set<Path> holders = new java.util.LinkedHashSet<>();
        final Path parent = root.getParent();
        if( root.getFileName().toString().equalsIgnoreCase( "img" ) ) holders.add( parent );
        else if( parent.getFileName() != null && parent.getFileName().toString().equalsIgnoreCase( "img" ) )
            holders.add( parent.getParent() );
        holders.add( tmp );

        for( final Path holder : holders )
        {
            final Path sounds = child( holder, "sound" );
            if( sounds == null || sounds.startsWith( root ) ) continue;
            final Path own = child( sounds, name );
            if( own != null ) copySounds( own, root.resolve( "sound" ), Collections.emptyList() );
            copySounds( sounds, root.resolve( "sound" ), all );
        }
    }

    private static void copySounds( final Path from, final Path to, final List<String> skipDirs ) throws IOException
    {
        final List<Path> files;
        try( java.util.stream.Stream<Path> s = Files.walk( from ) )
        {
            files = s.filter( Files::isRegularFile ).collect( java.util.stream.Collectors.toList() );
        }
        for( final Path f : files )
        {
            final Path rel = from.relativize( f );
            if( rel.getNameCount() > 1 && skipDirs.stream().anyMatch( rel.getName( 0 ).toString()::equalsIgnoreCase ) )
                continue;
            final Path dest = to.resolve( rel );
            if( Files.exists( dest ) ) continue;
            Files.createDirectories( dest.getParent() );
            Files.copy( f, dest );
        }
    }

    /** The sub-directory with this name, ignoring case, or null. */
    private static Path child( final Path dir, final String name ) throws IOException
    {
        try( DirectoryStream<Path> ds = Files.newDirectoryStream( dir ) )
        {
            for( final Path p : ds )
                if( Files.isDirectory( p ) && p.getFileName().toString().equalsIgnoreCase( name ) ) return p;
        }
        return null;
    }

    private static void moveInto( final Path src, final Path dest, final Path tmp ) throws IOException
    {
        if( src.equals( tmp ) )
        {
            Files.createDirectory( dest );
            try( DirectoryStream<Path> ds = Files.newDirectoryStream( tmp ) )
            {
                for( final Path p : ds ) Files.move( p, dest.resolve( p.getFileName() ) );
            }
        }
        else
        {
            Files.move( src, dest );
        }
    }

    private static boolean jsonRoot(Path root) {
        return Files.isRegularFile(root.resolve("manifest.json")) &&
            (Files.isDirectory(root.resolve("sprites")) || Files.isRegularFile(root.resolve("animation.json"))) &&
            !Files.isRegularFile(root.resolve("conf/actions.xml"));
    }

    /** Directory imports use the same isolated staging area. Do not follow links or copy launchers. */
    private static void copyFolder(Path folder, Path tmp) throws IOException {
        Path root = folder.toRealPath();
        if (tmp.toRealPath().startsWith(root)) throw new IOException("Select the pack folder only");
        int count = 0;
        long total = 0;
        try (var paths = Files.walk(root)) {
            var it = paths.iterator();
            while (it.hasNext()) {
                Path file = it.next();
                if (++count>MAX_ENTRIES) throw new IOException("Too many files");
                if (Files.isSymbolicLink(file) || !file.toRealPath().startsWith(root))
                    throw new IOException("Linked assets are not supported");
                if (!Files.isRegularFile(file) || !file.getFileName().toString()
                    .toLowerCase(Locale.ROOT).matches(".*[.](json|webp|png|xml|wav|properties|txt)")) continue;
                Path out = tmp.resolve(root.relativize(file));
                Files.createDirectories(out.getParent());
                try (var in = Files.newInputStream(file); var stream = Files.newOutputStream(out)) {
                    byte[] buffer = new byte[65536];
                    long written = 0;
                    for (int n; (n=in.read(buffer))!=-1;) {
                        if ((written+=n)>MAX_ENTRY_BYTES || (total+=n)>MAX_TOTAL_BYTES)
                            throw new IOException("Pack too large");
                        stream.write(buffer,0,n);
                    }
                }
            }
        }
    }

    private static void extract( final Path zip, final Path into ) throws IOException
    {
        long total = 0;
        int count = 0;
        final Path base = into.toAbsolutePath().normalize();
        try( ZipFile zf = new ZipFile( zip.toFile() ) )
        {
            final Enumeration<? extends ZipEntry> en = zf.entries();
            while( en.hasMoreElements() )
            {
                final ZipEntry e = en.nextElement();
                if( ++count > MAX_ENTRIES ) throw new IOException( "The zip has too many files." );
                final String name = e.getName().replace( '\\', '/' );
                // Some ZIP writers include an explicit empty root directory.
                // Ignore only that marker, never absolute child paths.
                if( name.equals( "/" ) && e.isDirectory() && e.getSize() == 0 ) continue;
                if( name.startsWith( "/" ) || name.contains( ":" ) )
                    throw new IOException( "Refusing unsafe path in zip: " + name );
                for( final String seg : name.split( "/" ) )
                    if( seg.equals( ".." ) ) throw new IOException( "Refusing unsafe path in zip: " + name );
                if( name.startsWith( "__MACOSX/" ) ) continue;

                // Legacy Shimeji distributions bundle their own launcher and libraries.
                // Never extract these files, but do not reject otherwise usable mascots.
                // Strip Windows-ignored trailing dots/spaces before checking the extension.
                final String leaf = name.substring( name.lastIndexOf( '/' ) + 1 )
                    .replaceFirst( "[. ]+$", "" );
                final int dot = leaf.lastIndexOf( '.' );
                final String ext = dot < 0 ? "" : leaf.substring( dot + 1 ).toLowerCase( Locale.ROOT );
                if( !e.isDirectory() && BANNED_EXT.contains( ext ) ) continue;

                final Path out = base.resolve( name ).normalize();
                if( !out.startsWith( base ) ) throw new IOException( "Refusing unsafe path in zip: " + name );

                if( e.isDirectory() ) { Files.createDirectories( out ); continue; }

                Files.createDirectories( out.getParent() );
                try( InputStream in = zf.getInputStream( e ); OutputStream os = Files.newOutputStream( out ) )
                {
                    final byte[] buf = new byte[ 64 * 1024 ];
                    long written = 0;
                    int n;
                    while( ( n = in.read( buf ) ) > 0 )
                    {
                        written += n;
                        total += n;
                        if( written > MAX_ENTRY_BYTES || total > MAX_TOTAL_BYTES )
                            throw new IOException( "The zip unpacks to far more data than a mascot should." );
                        os.write( buf, 0, n );
                    }
                }
            }
        }
        catch( final java.nio.file.InvalidPathException ex )
        {
            throw new IOException( "Refusing unsafe path in zip.", ex );
        }
        catch( final java.util.zip.ZipException ze )
        {
            throw new IOException( "That file isn't a valid zip: " + ze.getMessage() );
        }
    }

    /**
     * Outermost directories that contain conf/actions.xml (the extraction root counts). With none,
     * classic packs that rely on the shared conf/: img/&lt;name&gt;/shime1.png.
     */
    static List<Path> findMascotRoots( final Path tmp ) throws IOException
    {
        final List<Path> found = new ArrayList<>();
        try( java.util.stream.Stream<Path> s = Files.walk( tmp ) )
        {
            s.filter( Files::isDirectory )
             .filter( d -> jsonRoot(d) || Files.isRegularFile( d.resolve( "conf" ).resolve( "actions.xml" ) ) )
             .forEach( found::add );
        }
        if( found.isEmpty() )
        {
            try( java.util.stream.Stream<Path> s = Files.walk( tmp ) )
            {
                s.filter( d -> Files.isRegularFile( d.resolve( "shime1.png" ) ) )
                 .filter( d -> !d.equals( tmp ) && ( d.getFileName().toString().equalsIgnoreCase( "img" )
                     || d.getParent().getFileName().toString().equalsIgnoreCase( "img" ) ) )
                 .forEach( found::add );
            }
        }
        Collections.sort( found );
        final List<Path> outer = new ArrayList<>();
        for( final Path p : found )
        {
            boolean inside = false;
            for( final Path o : outer ) if( p.startsWith( o ) ) { inside = true; break; }
            if( !inside ) outer.add( p );
        }
        return outer;
    }

    static void deleteTree( final Path p )
    {
        try( java.util.stream.Stream<Path> s = Files.walk( p ) )
        {
            s.sorted( Collections.reverseOrder() ).forEach( x -> { try { Files.deleteIfExists( x ); } catch( final IOException ignored ) { } } );
        }
        catch( final IOException ignored ) { }
    }
}
