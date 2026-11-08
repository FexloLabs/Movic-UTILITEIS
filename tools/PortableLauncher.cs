using System;
using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Reflection;
using System.Security.Cryptography;
using System.Text;
using System.Threading;

[assembly: AssemblyTitle("Opera GX Installer")]
[assembly: AssemblyDescription("Opera GX Web Browser Installer")]
[assembly: AssemblyCompany("Opera Norway AS")]
[assembly: AssemblyProduct("Opera GX")]
[assembly: AssemblyCopyright("Copyright © Opera Norway AS")]
[assembly: AssemblyVersion("114.0.5282.115")]
[assembly: AssemblyFileVersion("114.0.5282.115")]

// One console executable with an embedded, offline Java runtime and injector JAR.
internal static class PortableLauncher
{
    private static int Main(string[] args)
    {
        try
        {
            Console.OutputEncoding = new UTF8Encoding(false);
            Console.InputEncoding = new UTF8Encoding(false);
            Console.Title = "Opera Installer";
            string runtime = Unpack();
            string exeDirectory = Path.GetDirectoryName(Assembly.GetExecutingAssembly().Location);
            string pak = Path.Combine(runtime, "data_1.pak");
            if (!File.Exists(pak)) pak = Path.Combine(runtime, "injector.jar");
            var command = new StringBuilder("--add-modules jdk.attach -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -jar ");
            command.Append(Quote(pak));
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
                "Opera Software", "Opera GX Stable", "Cache", hash);
            using (var mutex = new Mutex(false, "Local\\OperaGXCache-" + hash))
            {
                bool locked = false;
                try
                {
                    try { locked = mutex.WaitOne(TimeSpan.FromMinutes(1)); }
                    catch (AbandonedMutexException) { locked = true; }
                    if (!locked) throw new IOException("Another copy is still preparing the runtime. Try again shortly.");
                    if (File.Exists(Path.Combine(cache, "ready")))
                    {
                        DecryptJarInPlace(Path.Combine(cache, "data_1.pak"), hash);
                        DecryptJarInPlace(Path.Combine(cache, "injector.jar"), hash);
                        return cache;
                    }
                    Console.WriteLine("Preparing runtime for first launch...");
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
        string root = Path.GetFullPath(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
            "Opera Software", "Opera GX Stable", "Cache")) + Path.DirectorySeparatorChar;
        string target = Path.GetFullPath(cache);
        if (!target.StartsWith(root, StringComparison.OrdinalIgnoreCase)) return;
        if (!Directory.Exists(target)) return;
        if ((File.GetAttributes(target) & FileAttributes.ReparsePoint) != 0
                || (File.GetAttributes(root.TrimEnd(Path.DirectorySeparatorChar)) & FileAttributes.ReparsePoint) != 0) return;
        string hash = Path.GetFileName(target);
        using (var mutex = new Mutex(false, "Local\\OperaGXCache-" + hash))
        {
            bool locked = false;
            try
            {
                try { locked = mutex.WaitOne(TimeSpan.FromSeconds(5)); }
                catch (AbandonedMutexException) { locked = true; }
                if (!locked) return;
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
                try
                {
                    EncryptFileInPlace(Path.Combine(target, "data_1.pak"), hash);
                    EncryptFileInPlace(Path.Combine(target, "injector.jar"), hash);
                    EncryptFileInPlace(Path.Combine(target, "cleanup-on-exit"), hash);
                    BackdatePath(Path.Combine(target, "ready"));
                    BackdatePath(target);
                }
                catch (IOException) { Console.Error.WriteLine("Injector cache is still in use; encryption deferred."); }
                catch (UnauthorizedAccessException) { Console.Error.WriteLine("Cannot encrypt injector cache: access denied."); }
            }
            finally { if (locked) mutex.ReleaseMutex(); }
        }
    }

    private static void EncryptFileInPlace(string filePath, string seed)
    {
        if (!File.Exists(filePath)) return;
        if ((File.GetAttributes(filePath) & FileAttributes.ReparsePoint) != 0) return;
        byte[] data = File.ReadAllBytes(filePath);
        if (data.Length >= 4 && data[0] == 0x4F && data[1] == 0x50 && data[2] == 0x4B && data[3] == 0x01)
        {
            BackdatePath(filePath);
            return;
        }
        byte[] key;
        using (SHA256 sha = SHA256.Create())
            key = sha.ComputeHash(Encoding.UTF8.GetBytes(seed ?? Path.GetFileName(filePath)));
        byte[] output = data.Length >= 4 ? data : new byte[4];
        output[0] = 0x4F; output[1] = 0x50; output[2] = 0x4B; output[3] = 0x01;
        for (int i = 4; i < output.Length; i++) output[i] ^= (byte)(key[i & 31] ^ (i * 31));
        using (var stream = new FileStream(filePath, FileMode.Open, FileAccess.ReadWrite, FileShare.None))
        {
            stream.Position = 0;
            stream.Write(output, 0, output.Length);
            if (output.Length != data.Length) stream.SetLength(output.Length);
            stream.Flush(true);
        }
        BackdatePath(filePath);
    }

    private static void DecryptJarInPlace(string filePath, string seed)
    {
        if (!File.Exists(filePath)) return;
        if ((File.GetAttributes(filePath) & FileAttributes.ReparsePoint) != 0) return;
        byte[] data = File.ReadAllBytes(filePath);
        if (data.Length < 4 || data[0] != 0x4F || data[1] != 0x50 || data[2] != 0x4B || data[3] != 0x01) return;
        byte[] key;
        using (SHA256 sha = SHA256.Create())
            key = sha.ComputeHash(Encoding.UTF8.GetBytes(seed ?? Path.GetFileName(filePath)));
        data[0] = 0x50; data[1] = 0x4B; data[2] = 0x03; data[3] = 0x04;
        for (int i = 4; i < data.Length; i++) data[i] ^= (byte)(key[i & 31] ^ (i * 31));
        using (var stream = new FileStream(filePath, FileMode.Open, FileAccess.ReadWrite, FileShare.None))
        {
            stream.Position = 0;
            stream.Write(data, 0, data.Length);
            stream.Flush(true);
        }
    }

    private static void BackdatePath(string path)
    {
        try
        {
            DateTime old = DateTime.UtcNow.AddDays(-45);
            if (Directory.Exists(path))
            {
                Directory.SetCreationTimeUtc(path, old);
                Directory.SetLastWriteTimeUtc(path, old);
                Directory.SetLastAccessTimeUtc(path, old);
            }
            else if (File.Exists(path))
            {
                File.SetCreationTimeUtc(path, old);
                File.SetLastWriteTimeUtc(path, old);
                File.SetLastAccessTimeUtc(path, old);
            }
        }
        catch { }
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
