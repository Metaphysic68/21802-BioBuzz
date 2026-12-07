// Reads the controllers (gamepads) plugged into the laptop and prints them, so the BioBuzz simulation
// can use them as gamepad1 and gamepad2. Controllers.java starts it with PowerShell (Add-Type compiles
// this file on the spot); nothing needs installing.
//
// Reads two Windows APIs. Neither needs a window to have focus:
//   - XInput: Xbox controllers, and any controller in Xbox mode (Logitech F310 on "X", DS4Windows, Steam).
//   - winmm (classic joystick): everything else Windows sees as a game controller: PS4, PS5, Etpark,
//     Logitech F310 on "D".
//
// Output: one line every 10 ms with every connected controller:
//   P;X,slot,buttons,leftTrigger,rightTrigger,lx,ly,rx,ry;J,id,vid,pid,x,y,z,r,u,v,buttons,pov,name;...
// X carries XInput's raw numbers. J carries each axis as a 0 to 1 fraction of its range (-1 if the
// controller doesn't have that axis).
//
// C# 5 on purpose (it's what PowerShell 5.1 compiles): no $"...", ?. or nameof.

using System;
using System.Diagnostics;
using System.Globalization;
using System.Runtime.InteropServices;
using System.Text;
using System.Threading;

public static class BioBuzzControllers {

    [StructLayout(LayoutKind.Sequential)]
    private struct XInputState {
        public uint packet;
        public ushort buttons;
        public byte leftTrigger;
        public byte rightTrigger;
        public short lx, ly, rx, ry;
    }

    [DllImport("xinput1_4.dll")]
    private static extern uint XInputGetState(uint slot, out XInputState state);

    [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
    private struct JoyCaps {
        public ushort mid, pid;
        [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 32)] public string name;
        public uint xMin, xMax, yMin, yMax, zMin, zMax, numButtons, periodMin, periodMax;
        public uint rMin, rMax, uMin, uMax, vMin, vMax, caps, maxAxes, numAxes, maxButtons;
        [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 32)] public string regKey;
        [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 260)] public string oemVxd;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct JoyInfoEx {
        public uint size, flags, x, y, z, r, u, v, buttons, buttonNumber, pov, reserved1, reserved2;
    }

    [DllImport("winmm.dll")]
    private static extern uint joyGetNumDevs();

    [DllImport("winmm.dll", CharSet = CharSet.Unicode)]
    private static extern uint joyGetDevCapsW(UIntPtr id, ref JoyCaps caps, uint size);

    [DllImport("winmm.dll")]
    private static extern uint joyGetPosEx(uint id, ref JoyInfoEx info);

    private const uint JOY_RETURNALL = 0xFF;
    private const int POLL_MS = 10;
    /** Looking for new controllers is slow in both APIs, so it's done once a second. */
    private const int SCAN_MS = 1000;

    public static void Run() {
        // When Java finishes (or dies), its end of the input closes and this closes too.
        Thread watcher = new Thread(delegate () {
            try { while (Console.In.Read() >= 0) { } } catch (Exception) { }
            Environment.Exit(0);
        });
        watcher.IsBackground = true;
        watcher.Start();

        uint joyCount = Math.Min(joyGetNumDevs(), 16u);
        bool[] xConnected = new bool[4];
        bool[] joyConnected = new bool[joyCount];
        JoyCaps[] joyCaps = new JoyCaps[joyCount];
        Stopwatch clock = Stopwatch.StartNew();
        long nextScan = 0;
        CultureInfo inv = CultureInfo.InvariantCulture;

        while (true) {
            bool scan = clock.ElapsedMilliseconds >= nextScan;
            if (scan) {
                nextScan = clock.ElapsedMilliseconds + SCAN_MS;
            }
            StringBuilder line = new StringBuilder("P");

            for (uint slot = 0; slot < 4; slot++) {
                if (!xConnected[slot] && !scan) continue;
                XInputState s;
                xConnected[slot] = XInputGetState(slot, out s) == 0;
                if (!xConnected[slot]) continue;
                line.Append(";X,").Append(slot).Append(',').Append(s.buttons)
                    .Append(',').Append(s.leftTrigger).Append(',').Append(s.rightTrigger)
                    .Append(',').Append(s.lx).Append(',').Append(s.ly)
                    .Append(',').Append(s.rx).Append(',').Append(s.ry);
            }

            for (uint id = 0; id < joyCount; id++) {
                if (!joyConnected[id] && !scan) continue;
                JoyInfoEx info = new JoyInfoEx();
                info.size = (uint) Marshal.SizeOf(typeof(JoyInfoEx));
                info.flags = JOY_RETURNALL;
                bool was = joyConnected[id];
                joyConnected[id] = joyGetPosEx(id, ref info) == 0;
                if (!joyConnected[id]) continue;
                if (!was) {
                    JoyCaps caps = new JoyCaps();
                    joyGetDevCapsW(new UIntPtr(id), ref caps, (uint) Marshal.SizeOf(typeof(JoyCaps)));
                    joyCaps[id] = caps;
                }
                JoyCaps c = joyCaps[id];
                string name = (c.name ?? "").Replace(',', ' ').Replace(';', ' ');
                line.Append(";J,").Append(id)
                    .Append(',').Append(c.mid.ToString("X4")).Append(',').Append(c.pid.ToString("X4"))
                    .Append(',').Append(Fraction(info.x, c.xMin, c.xMax).ToString("F4", inv))
                    .Append(',').Append(Fraction(info.y, c.yMin, c.yMax).ToString("F4", inv))
                    .Append(',').Append(Fraction(info.z, c.zMin, c.zMax).ToString("F4", inv))
                    .Append(',').Append(Fraction(info.r, c.rMin, c.rMax).ToString("F4", inv))
                    .Append(',').Append(Fraction(info.u, c.uMin, c.uMax).ToString("F4", inv))
                    .Append(',').Append(Fraction(info.v, c.vMin, c.vMax).ToString("F4", inv))
                    .Append(',').Append(info.buttons).Append(',').Append(info.pov)
                    .Append(',').Append(name);
            }

            Console.Out.WriteLine(line.ToString());
            Console.Out.Flush();
            Thread.Sleep(POLL_MS);
        }
    }

    /** Where an axis is within its range, from 0 to 1. An axis the controller doesn't have gives -1. */
    private static double Fraction(uint value, uint min, uint max) {
        if (max <= min) return -1;
        double f = (value - (double) min) / (max - (double) min);
        return f < 0 ? 0 : (f > 1 ? 1 : f);
    }
}
