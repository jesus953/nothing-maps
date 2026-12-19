<#
.SYNOPSIS
  Captura como PNG la ventana del Desktop Head Unit (plan-auto.md §5.1, T9.2).

.DESCRIPTION
  Usa PrintWindow (con fallback a BitBlt) sobre la ventana visible cuyo titulo coincide con
  -WindowTitle. Pensado para cuando la consola del DHU instalado no admite el comando
  "screenshot <fichero>" (build 2022-03-30 / "2.0-windows": confirmado sin efecto por T9.0/T9.2,
  ni por consola tampoco responde a "quit" via stdin redirigido -- ver LEEME.md).

.PARAMETER OutFile
  Ruta del PNG de salida (se crean las carpetas intermedias si hacen falta).

.PARAMETER WindowTitle
  Titulo exacto de la ventana a capturar. Por defecto el del DHU.

.EXAMPLE
  powershell -File tools\auto\capture-window.ps1 -OutFile docs\capturas\auto\t9.0-lanzador-800x480.png
#>
param(
    [Parameter(Mandatory = $true)][string]$OutFile,
    [string]$WindowTitle = "Android Auto - Desktop Head Unit"
)

$ErrorActionPreference = "Stop"

Add-Type -ReferencedAssemblies System.Drawing @'
using System;
using System.Drawing;
using System.Drawing.Imaging;
using System.Runtime.InteropServices;
using System.Text;
using System.Collections.Generic;

public class DhuWindowCapture {
    [DllImport("user32.dll")] static extern bool EnumWindows(EnumWindowsProc lpEnumFunc, IntPtr lParam);
    delegate bool EnumWindowsProc(IntPtr hWnd, IntPtr lParam);
    [DllImport("user32.dll")] static extern int GetWindowText(IntPtr hWnd, StringBuilder text, int count);
    [DllImport("user32.dll")] static extern bool IsWindowVisible(IntPtr hWnd);
    [DllImport("user32.dll")] static extern bool GetWindowRect(IntPtr hWnd, out RECT rect);
    [DllImport("user32.dll")] static extern bool SetForegroundWindow(IntPtr hWnd);
    [DllImport("user32.dll")] static extern bool ShowWindow(IntPtr hWnd, int nCmdShow);
    [DllImport("user32.dll")] static extern IntPtr GetDC(IntPtr hWnd);
    [DllImport("user32.dll")] static extern int ReleaseDC(IntPtr hWnd, IntPtr hDC);
    [DllImport("user32.dll")] static extern bool PrintWindow(IntPtr hWnd, IntPtr hdcBlt, uint nFlags);
    [DllImport("gdi32.dll")] static extern bool BitBlt(IntPtr hdcDest, int xDest, int yDest, int wDest, int hDest, IntPtr hdcSrc, int xSrc, int ySrc, int rop);

    [StructLayout(LayoutKind.Sequential)]
    struct RECT { public int Left, Top, Right, Bottom; }

    const int SW_RESTORE = 9;
    const uint PW_RENDERFULLCONTENT = 0x00000002;
    const int SRCCOPY = 0x00CC0020;

    public static IntPtr FindByTitle(string title) {
        IntPtr found = IntPtr.Zero;
        EnumWindows((hWnd, lParam) => {
            if (IsWindowVisible(hWnd)) {
                var sb = new StringBuilder(512);
                GetWindowText(hWnd, sb, 512);
                if (sb.ToString() == title) { found = hWnd; return false; }
            }
            return true;
        }, IntPtr.Zero);
        return found;
    }

    public static List<string> ListTitles() {
        var results = new List<string>();
        EnumWindows((hWnd, lParam) => {
            if (IsWindowVisible(hWnd)) {
                var sb = new StringBuilder(512);
                GetWindowText(hWnd, sb, 512);
                if (sb.Length > 0) results.Add(sb.ToString());
            }
            return true;
        }, IntPtr.Zero);
        return results;
    }

    public static void Capture(IntPtr hWnd, string outFile) {
        ShowWindow(hWnd, SW_RESTORE);
        SetForegroundWindow(hWnd);
        System.Threading.Thread.Sleep(200);

        RECT rect;
        GetWindowRect(hWnd, out rect);
        int width = rect.Right - rect.Left;
        int height = rect.Bottom - rect.Top;
        if (width <= 0 || height <= 0) throw new Exception("La ventana tiene tamano invalido (" + width + "x" + height + ").");

        using (var bmp = new Bitmap(width, height, PixelFormat.Format32bppArgb))
        using (var g = Graphics.FromImage(bmp)) {
            IntPtr hdc = g.GetHdc();
            bool ok = PrintWindow(hWnd, hdc, PW_RENDERFULLCONTENT);
            g.ReleaseHdc(hdc);
            if (!ok) {
                // Alternativa: copiar el escritorio bajo la ventana (menos fiable con VirtualDisplay/GPU).
                IntPtr srcDc = GetDC(IntPtr.Zero);
                IntPtr dstDc = g.GetHdc();
                BitBlt(dstDc, 0, 0, width, height, srcDc, rect.Left, rect.Top, SRCCOPY);
                g.ReleaseHdc(dstDc);
                ReleaseDC(IntPtr.Zero, srcDc);
            }
            bmp.Save(outFile, ImageFormat.Png);
        }
    }
}
'@ -ErrorAction Stop

$dir = Split-Path -Parent $OutFile
if ($dir -and -not (Test-Path $dir)) { New-Item -ItemType Directory -Force -Path $dir | Out-Null }

$hwnd = [DhuWindowCapture]::FindByTitle($WindowTitle)
if ($hwnd -eq [IntPtr]::Zero) {
    Write-Host "No se encuentra una ventana visible con el titulo '$WindowTitle'. Ventanas visibles:"
    [DhuWindowCapture]::ListTitles() | ForEach-Object { Write-Host "  - $_" }
    throw "Ventana no encontrada."
}

[DhuWindowCapture]::Capture($hwnd, (Resolve-Path -LiteralPath (Split-Path -Parent $OutFile)).Path + "\" + (Split-Path -Leaf $OutFile))
Write-Host "Captura guardada en $OutFile"
