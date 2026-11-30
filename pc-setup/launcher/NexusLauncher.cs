using System;
using System.Diagnostics;
using System.IO;
using System.Threading;
using System.Windows.Forms;

internal static class NexusLauncher
{
    private const string ActivationEvent = @"Local\PocketNexus.Host.Dashboard.v1";

    [STAThread]
    private static int Main(string[] args)
    {
        bool smoke = args.Length == 1 && args[0] == "--smoke-test";
        try
        {
            if (args.Length != 0 && !smoke)
                throw new ArgumentException("Unsupported launcher argument.");
            string folder = AppDomain.CurrentDomain.BaseDirectory;
            string script = Path.Combine(folder, "PocketNexus-PC.ps1");
            if (!File.Exists(script))
                throw new FileNotFoundException("Extract the entire NexusHost-dev.zip archive before running PocketNexus.exe.", script);
            if (smoke)
                return Run(script, folder, true);

            bool created;
            using (var activation = new EventWaitHandle(false, EventResetMode.AutoReset, ActivationEvent, out created))
            {
                if (!created)
                {
                    activation.Set();
                    return 0;
                }
                int code = Run(script, folder, false);
                if (code != 0)
                    throw new InvalidOperationException("The Windows companion exited with code " + code + ".");
                return 0;
            }
        }
        catch (Exception ex)
        {
            if (!smoke)
                MessageBox.Show(ex.Message + "\r\n\r\nLog: " +
                    Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                    @"ArtemisPocket\pocket-nexus-pc.log"), "Pocket Nexus - startup failed",
                    MessageBoxButtons.OK, MessageBoxIcon.Error);
            return 1;
        }
    }

    private static int Run(string script, string folder, bool smoke)
    {
        string powershell = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.System),
            @"WindowsPowerShell\v1.0\powershell.exe");
        var start = new ProcessStartInfo
        {
            FileName = powershell,
            Arguments = "-STA -NoProfile -NonInteractive -ExecutionPolicy Bypass -File \"" +
                script + "\" -Background " + (smoke ? "-LaunchSmokeTest" : "-ShowDashboard"),
            WorkingDirectory = folder,
            UseShellExecute = false,
            CreateNoWindow = true
        };
        using (Process child = Process.Start(start))
        {
            if (child == null) throw new InvalidOperationException("Could not start Windows PowerShell.");
            if (smoke && !child.WaitForExit(90000))
            {
                child.Kill();
                child.WaitForExit();
                return 1;
            }
            child.WaitForExit();
            return child.ExitCode;
        }
    }
}
