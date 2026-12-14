package com.group_finity.mascot.win.jna;

import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.win32.StdCallLibrary;

/**
 * Original Author: Yuki Yamada of Group Finity (http://www.group-finity.com/Shimeji/)
 * Currently developed by Shimeji-ee Group.
 */

public interface Gdi32 extends StdCallLibrary {

	Gdi32 INSTANCE = (Gdi32) Native.loadLibrary("Gdi32", Gdi32.class);

	Pointer CreateCompatibleDC(Pointer HDC);

	Pointer SelectObject(Pointer HDC, Pointer HGDIOBJ);

	int DeleteDC(Pointer hdc);
	int SetStretchBltMode(Pointer hdc, int mode);
	int SetBrushOrgEx(Pointer hdc, int x, int y, Pointer previous);
	int StretchBlt(Pointer dest, int x, int y, int width, int height,
			Pointer src, int srcX, int srcY, int srcWidth, int srcHeight, int rasterOp);
	int GdiFlush();

	int DIB_RGB_COLORS = 0;

	Pointer CreateDIBSection(Pointer hdc,BITMAPINFOHEADER pbmi,int iUsage,Pointer ppvBits,Pointer hSection,int dwOffset);

	int GetObjectW(Pointer hgdiobj, int cbBuffer, BITMAP lpvObject);

	int DeleteObject(Pointer hObject);

	Pointer CreateRectRgn(
			  int nLeftRect,
			  int nTopRect,
			  int nRightRect,
			  int nBottomRect
			);
	int GetRgnBox( Pointer hrgn, RECT lprc );
}
