# Orbit: lists the programs playing sound (list <game's process>), or prints what one plays as raw 48 kHz 16-bit stereo
# until it is stopped (capture <program> <game's process>). Only Windows' own sound API is used.
param([string]$Mode, [string]$Target, [string]$Game)
$ErrorActionPreference = 'Stop'
Add-Type -TypeDefinition @'
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Runtime.InteropServices;
using System.Threading;

namespace Orbit {
	[ComImport, Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")]
	class MMDeviceEnumerator { }

	[ComImport, Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
	interface IMMDeviceEnumerator {
		[PreserveSig] int EnumAudioEndpoints(int flow, int state, out IMMDeviceCollection devices);
		[PreserveSig] int GetDefaultAudioEndpoint(int flow, int role, out IMMDevice device);
	}

	[ComImport, Guid("0BD7A1BE-7A1A-44DB-8397-CC5392387B5E"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
	interface IMMDeviceCollection {
		[PreserveSig] int GetCount(out int count);
		[PreserveSig] int Item(int index, out IMMDevice device);
	}

	[ComImport, Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
	interface IMMDevice {
		[PreserveSig] int Activate(ref Guid iid, int context, IntPtr parameters, [MarshalAs(UnmanagedType.IUnknown)] out object made);
	}

	[ComImport, Guid("77AA99A0-1BD6-484F-8BC7-2C654C9A9B6F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
	interface IAudioSessionManager2 {
		[PreserveSig] int GetAudioSessionControl(IntPtr session, int flags, out IntPtr control);
		[PreserveSig] int GetSimpleAudioVolume(IntPtr session, int flags, out IntPtr volume);
		[PreserveSig] int GetSessionEnumerator(out IAudioSessionEnumerator sessions);
	}

	[ComImport, Guid("E2F5BB11-0570-40CA-ACDD-3AA01277DEE8"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
	interface IAudioSessionEnumerator {
		[PreserveSig] int GetCount(out int count);
		[PreserveSig] int GetSession(int index, [MarshalAs(UnmanagedType.IUnknown)] out object session);
	}

	[ComImport, Guid("BFB7FF88-7239-4FC9-8FA2-07C950BE9C6D"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
	interface IAudioSessionControl2 {
		[PreserveSig] int GetState(out int state);
		[PreserveSig] int GetDisplayName(out IntPtr name);
		[PreserveSig] int SetDisplayName(IntPtr name, IntPtr context);
		[PreserveSig] int GetIconPath(out IntPtr path);
		[PreserveSig] int SetIconPath(IntPtr path, IntPtr context);
		[PreserveSig] int GetGroupingParam(out Guid group);
		[PreserveSig] int SetGroupingParam(ref Guid group, IntPtr context);
		[PreserveSig] int RegisterAudioSessionNotification(IntPtr events);
		[PreserveSig] int UnregisterAudioSessionNotification(IntPtr events);
		[PreserveSig] int GetSessionIdentifier(out IntPtr id);
		[PreserveSig] int GetSessionInstanceIdentifier(out IntPtr id);
		[PreserveSig] int GetProcessId(out uint process);
		[PreserveSig] int IsSystemSoundsSession();
	}

	[ComImport, Guid("1CB9AD4C-DBFA-4C32-B178-C2F568A703B2"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
	interface IAudioClient {
		[PreserveSig] int Initialize(int mode, uint flags, long duration, long period, IntPtr format, IntPtr session);
		[PreserveSig] int GetBufferSize(out uint frames);
		[PreserveSig] int GetStreamLatency(out long latency);
		[PreserveSig] int GetCurrentPadding(out uint frames);
		[PreserveSig] int IsFormatSupported(int mode, IntPtr format, out IntPtr closest);
		[PreserveSig] int GetMixFormat(out IntPtr format);
		[PreserveSig] int GetDevicePeriod(out long normal, out long least);
		[PreserveSig] int Start();
		[PreserveSig] int Stop();
		[PreserveSig] int Reset();
		[PreserveSig] int SetEventHandle(IntPtr handle);
		[PreserveSig] int GetService(ref Guid iid, [MarshalAs(UnmanagedType.IUnknown)] out object service);
	}

	[ComImport, Guid("C8ADBD64-E71E-48A0-A4DE-185C395CD317"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
	interface IAudioCaptureClient {
		[PreserveSig] int GetBuffer(out IntPtr data, out uint frames, out uint flags, out ulong position, out ulong time);
		[PreserveSig] int ReleaseBuffer(uint frames);
		[PreserveSig] int GetNextPacketSize(out uint frames);
	}

	[ComImport, Guid("72A22D78-CDE4-431D-B8CC-843A71199B6D"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
	interface IActivateAudioInterfaceAsyncOperation {
		[PreserveSig] int GetActivateResult(out int result, [MarshalAs(UnmanagedType.IUnknown)] out object made);
	}

	[ComImport, Guid("41D949AB-9862-444A-80F6-C261334DA5EB"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
	interface IActivateAudioInterfaceCompletionHandler {
		void ActivateCompleted(IActivateAudioInterfaceAsyncOperation operation);
	}

	[ComImport, Guid("94EA2B94-E9CC-49E0-C0FF-EE64CA8F5B90"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
	interface IAgileObject { }

	class Handler : IActivateAudioInterfaceCompletionHandler, IAgileObject {
		public readonly ManualResetEvent Done = new ManualResetEvent(false);
		public void ActivateCompleted(IActivateAudioInterfaceAsyncOperation operation) { Done.Set(); }
	}

	public static class Sound {
		[DllImport("Mmdevapi.dll", ExactSpelling = true)]
		static extern int ActivateAudioInterfaceAsync([MarshalAs(UnmanagedType.LPWStr)] string device, ref Guid iid, IntPtr parameters,
			IActivateAudioInterfaceCompletionHandler handler, out IActivateAudioInterfaceAsyncOperation operation);

		static void Check(int result, string what) {
			if (result < 0) { throw new Exception(what + " failed: 0x" + result.ToString("X8")); }
		}

		// The programs with a sound session, on every output: process and name.
		static Dictionary<int, string> Sessions(int game) {
			Dictionary<int, string> found = new Dictionary<int, string>();
			IMMDeviceEnumerator enumerator = (IMMDeviceEnumerator)(object)new MMDeviceEnumerator();
			IMMDeviceCollection devices;
			Check(enumerator.EnumAudioEndpoints(0, 1, out devices), "EnumAudioEndpoints");
			int deviceCount;
			devices.GetCount(out deviceCount);
			for (int d = 0; d < deviceCount; d++) {
				IMMDevice device;
				if (devices.Item(d, out device) < 0) { continue; }
				Guid iid = new Guid("77AA99A0-1BD6-484F-8BC7-2C654C9A9B6F");
				object made;
				if (device.Activate(ref iid, 23, IntPtr.Zero, out made) < 0) { continue; }
				IAudioSessionEnumerator sessions;
				if (((IAudioSessionManager2)made).GetSessionEnumerator(out sessions) < 0) { continue; }
				int count;
				sessions.GetCount(out count);
				for (int i = 0; i < count; i++) {
					object session;
					if (sessions.GetSession(i, out session) < 0) { continue; }
					IAudioSessionControl2 control = session as IAudioSessionControl2;
					uint process;
					if (control == null || control.IsSystemSoundsSession() == 0 || control.GetProcessId(out process) < 0 || process == 0 || process == game) { continue; }
					try {
						found[(int)process] = Process.GetProcessById((int)process).ProcessName;
					} catch (ArgumentException) {
						// gone
					}
				}
			}
			return found;
		}

		public static void List(int game) {
			Console.OutputEncoding = System.Text.Encoding.UTF8;
			foreach (KeyValuePair<int, string> entry in Sessions(game)) {
				string title = "";
				try {
					ProcessModule module = Process.GetProcessById(entry.Key).MainModule;
					title = module == null ? "" : module.FileVersionInfo.FileDescription;
				} catch (Exception) {
					// not allowed to look
				}
				Console.WriteLine(entry.Value + "\t" + (title ?? ""));
			}
		}

		// The program's first process that has a sound session (its child processes are heard with it).
		static int Find(string name, int game) {
			int found = 0;
			foreach (KeyValuePair<int, string> entry in Sessions(game)) {
				if (String.Equals(entry.Value, name, StringComparison.OrdinalIgnoreCase)) { found = entry.Key; }
			}
			return found;
		}

		public static void Capture(string name, int game) {
			Stream output = Console.OpenStandardOutput();
			while (true) {
				int process = Find(name, game);
				if (process == 0) {
					Thread.Sleep(1000);
					continue;
				}
				Listen(process, output);
			}
		}

		static void Listen(int process, Stream output) {
			// AUDIOCLIENT_ACTIVATION_PARAMS: process loopback, the process and its children.
			IntPtr parameters = Marshal.AllocHGlobal(12);
			Marshal.WriteInt32(parameters, 0, 1);
			Marshal.WriteInt32(parameters, 4, process);
			Marshal.WriteInt32(parameters, 8, 0);
			// A PROPVARIANT holding it as a blob.
			IntPtr variant = Marshal.AllocHGlobal(24);
			for (int i = 0; i < 24; i += 4) { Marshal.WriteInt32(variant, i, 0); }
			Marshal.WriteInt16(variant, 0, 65);
			Marshal.WriteInt32(variant, 8, 12);
			Marshal.WriteIntPtr(variant, IntPtr.Size == 8 ? 16 : 12, parameters);
			Guid clientId = new Guid("1CB9AD4C-DBFA-4C32-B178-C2F568A703B2");
			Handler handler = new Handler();
			IActivateAudioInterfaceAsyncOperation operation;
			Check(ActivateAudioInterfaceAsync("VAD\\Process_Loopback", ref clientId, variant, handler, out operation), "ActivateAudioInterfaceAsync");
			if (!handler.Done.WaitOne(8000)) { throw new Exception("Windows did not answer"); }
			int result;
			object made;
			Check(operation.GetActivateResult(out result, out made), "GetActivateResult");
			Check(result, "Process loopback");
			IAudioClient client = (IAudioClient)made;
			// WAVEFORMATEX: 48 kHz, 16-bit, stereo.
			IntPtr format = Marshal.AllocHGlobal(18);
			Marshal.WriteInt16(format, 0, 1);
			Marshal.WriteInt16(format, 2, 2);
			Marshal.WriteInt32(format, 4, 48000);
			Marshal.WriteInt32(format, 8, 192000);
			Marshal.WriteInt16(format, 12, 4);
			Marshal.WriteInt16(format, 14, 16);
			Marshal.WriteInt16(format, 16, 0);
			// Loopback, event-driven, converted to this format.
			Check(client.Initialize(0, 0x00020000u | 0x00040000u | 0x80000000u, 2000000, 0, format, IntPtr.Zero), "Initialize");
			AutoResetEvent ready = new AutoResetEvent(false);
			Check(client.SetEventHandle(ready.SafeWaitHandle.DangerousGetHandle()), "SetEventHandle");
			Guid captureId = new Guid("C8ADBD64-E71E-48A0-A4DE-185C395CD317");
			object service;
			Check(client.GetService(ref captureId, out service), "GetService");
			IAudioCaptureClient capture = (IAudioCaptureClient)service;
			Check(client.Start(), "Start");
			int alive = 0;
			while (true) {
				ready.WaitOne(200);
				uint frames;
				while (capture.GetNextPacketSize(out frames) >= 0 && frames > 0) {
					IntPtr data;
					uint flags;
					ulong position, time;
					Check(capture.GetBuffer(out data, out frames, out flags, out position, out time), "GetBuffer");
					byte[] bytes = new byte[frames * 4];
					// 2: silence, whatever the buffer holds.
					if ((flags & 2) == 0) { Marshal.Copy(data, bytes, 0, bytes.Length); }
					capture.ReleaseBuffer(frames);
					output.Write(bytes, 0, bytes.Length);
				}
				output.Flush();
				if (++alive % 100 == 0) {
					try {
						Process.GetProcessById(process);
					} catch (ArgumentException) {
						client.Stop();
						return;
					}
				}
			}
		}
	}
}
'@
if ($Mode -eq 'list') { [Orbit.Sound]::List([int]$Target) } else { [Orbit.Sound]::Capture($Target, [int]$Game) }
