using System;
using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Reflection;
using System.Security.Cryptography;
using System.Text;
using System.Threading;

// One console executable with an embedded, offline Java runtime and injector JAR.
internal static class PortableLauncher
{
    private static int Main(string[] args)
    {
        try
        {
            Console.OutputEncoding = new UTF8Encoding(false);
            Console.InputEncoding = new UTF8Encoding(false);
            Console.Title = "Movic Injector";
            string runtime = Unpack();
            string exeDirectory = Path.GetDirectoryName(Assembly.GetExecutingAssembly().Location);
            var command = new StringBuilder("--add-modules jdk.attach -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -jar ");
            command.Append(Quote(Path.Combine(runtime, "injector.jar")));
            foreach (string argument in args) command.Append(" ").Append(Quote(argument));
            var start = new ProcessStartInfo(Path.Combine(runtime, "runtime", "bin", "java.exe"), command.ToString());
            start.UseShellExecute = false;
            start.WorkingDirectory = exeDirectory;
            // An installed JDK or global Java options must not change the bundled runtime.
            start.EnvironmentVariables.Remove("JAVA_TOOL_OPTIONS");
            start.EnvironmentVariables.Remove("JDK_JAVA_OPTIONS");
            start.EnvironmentVariables.Remove("_JAVA_OPTIONS");
            int result;
            using (Process process = Process.Start(start))
            {
                process.WaitForExit();
                result = process.ExitCode;
            }
            CleanupAfterExit(runtime);
            return result;
        }
        catch (Exception error)
        {
            Console.Error.WriteLine("Cannot start Movic Injector: " + error.Message);
            if (!Console.IsInputRedirected)
            {
                Console.WriteLine("Press any key to close...");
                Console.ReadKey(true);
            }
            return 1;
        }
    }

    private static string Unpack()
    {
        using (Stream payload = Assembly.GetExecutingAssembly().GetManifestResourceStream("payload.zip"))
        {
            if (payload == null) throw new InvalidOperationException("Embedded runtime is missing");
            string hash;
            using (SHA256 digest = SHA256.Create())
                hash = BitConverter.ToString(digest.ComputeHash(payload)).Replace("-", "").ToLowerInvariant();
            payload.Position = 0;
            string cache = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                "MovicInjector", hash);
            using (var mutex = new Mutex(false, "Local\\MovicInjector-" + hash))
            {
                bool locked = false;
                try
                {
                    try { locked = mutex.WaitOne(TimeSpan.FromMinutes(1)); }
                    catch (AbandonedMutexException) { locked = true; }
                    if (!locked) throw new IOException("Another copy is still preparing the runtime. Try again shortly.");
                    if (File.Exists(Path.Combine(cache, "ready"))) return cache;
                    Console.WriteLine("Preparing Movic Injector for first launch...");
                    // A unique staging folder prevents a partial first extraction from becoming the active cache.
                    string staging = cache + "-" + Guid.NewGuid().ToString("N");
                    Directory.CreateDirectory(staging);
                    string root = Path.GetFullPath(staging) + Path.DirectorySeparatorChar;
                    using (var zip = new ZipArchive(payload, ZipArchiveMode.Read, true))
                    {
                        foreach (ZipArchiveEntry entry in zip.Entries)
                        {
                            string destination = Path.GetFullPath(Path.Combine(staging, entry.FullName));
                            if (!destination.StartsWith(root, StringComparison.OrdinalIgnoreCase))
                                throw new IOException("Invalid runtime entry");
                            if (entry.Name.Length == 0) { Directory.CreateDirectory(destination); continue; }
                            Directory.CreateDirectory(Path.GetDirectoryName(destination));
                            using (Stream input = entry.Open())
                            using (Stream output = File.Create(destination)) input.CopyTo(output);
                        }
                    }
                    File.WriteAllText(Path.Combine(staging, "ready"), hash);
                    Directory.Move(staging, cache);
                    return cache;
                }
                finally { if (locked) mutex.ReleaseMutex(); }
            }
        }
    }

    private static void CleanupAfterExit(string cache)
    {
        if (!File.Exists(Path.Combine(cache, "cleanup-on-exit"))) return;
        string root = Path.GetFullPath(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "MovicInjector")) + Path.DirectorySeparatorChar;
        string target = Path.GetFullPath(cache);
        if (!target.StartsWith(root, StringComparison.OrdinalIgnoreCase)) return;
        if ((File.GetAttributes(target) & FileAttributes.ReparsePoint) != 0
                || (File.GetAttributes(root.TrimEnd(Path.DirectorySeparatorChar)) & FileAttributes.ReparsePoint) != 0) return;
        // Another injector can be using this same runtime.
        foreach (Process candidate in Process.GetProcessesByName("java"))
        {
            using (candidate)
            {
                try
                {
                    if (candidate.MainModule.FileName.StartsWith(target + Path.DirectorySeparatorChar, StringComparison.OrdinalIgnoreCase)) return;
                }
                catch { return; }
            }
        }
        try { DeleteCacheTree(target, target + Path.DirectorySeparatorChar); }
        catch (IOException) { Console.Error.WriteLine("Injector cache is still in use; cleanup deferred."); }
        catch (UnauthorizedAccessException) { Console.Error.WriteLine("Cannot remove injector cache: access denied."); }
    }

    private static void DeleteCacheTree(string directory, string allowedRoot)
    {
        foreach (string file in Directory.GetFiles(directory)) File.Delete(file);
        foreach (string child in Directory.GetDirectories(directory))
        {
            string absolute = Path.GetFullPath(child);
            if (!absolute.StartsWith(allowedRoot, StringComparison.OrdinalIgnoreCase)) throw new IOException("Invalid cache path");
            if ((File.GetAttributes(child) & FileAttributes.ReparsePoint) != 0) Directory.Delete(child);
            else DeleteCacheTree(child, allowedRoot);
        }
        Directory.Delete(directory);
    }

    private static string Quote(string value)
    {
        var result = new StringBuilder("\"");
        int slashes = 0;
        foreach (char character in value)
        {
            if (character == '\\') { slashes++; continue; }
            if (character == '"') result.Append('\\', slashes * 2 + 1).Append('"');
            else result.Append('\\', slashes).Append(character);
            slashes = 0;
        }
        return result.Append('\\', slashes * 2).Append('"').ToString();
    }
}
