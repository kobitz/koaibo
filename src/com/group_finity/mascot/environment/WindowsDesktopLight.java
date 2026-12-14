package com.group_finity.mascot.environment;

import java.awt.Rectangle;
import java.util.ArrayDeque;

import com.sun.jna.Function;
import com.sun.jna.Native;
import com.sun.jna.Memory;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.PointerByReference;

/** A D3D11 desktop duplication session, owned entirely by one capture worker. */
final class WindowsDesktopLight implements AutoCloseable
{
    private static final int DXGI_NOT_FOUND = 0x887A0002;
    private static final int DXGI_WAIT_TIMEOUT = 0x887A0027;
    private static final int BGRA8 = 87;
    private static final int D3D11_SDK_VERSION = 7, D3D11_CREATE_DEVICE_BGRA_SUPPORT = 0x20;
    private static final int BIND_SHADER_RESOURCE = 0x8, BIND_RENDER_TARGET = 0x20;
    private static final int GENERATE_MIPMAPS = 1, USAGE_DEFAULT = 0, USAGE_STAGING = 3;
    private static final int CPU_ACCESS_READ = 0x20000, MAP_READ = 1;
    // DXGI_OUTPUT_DESC starts with a WCHAR[32], then a RECT and a BOOL.
    private static final int OUTPUT_RECT = 64, OUTPUT_ATTACHED = 80;
    // COM slots include the inherited methods, as in the Windows SDK C vtables.
    private static final int QUERY_INTERFACE = 0, RELEASE = 2;
    private static final int ENUM_ADAPTERS = 12, ENUM_OUTPUTS = 7, OUTPUT_GET_DESC = 7;
    private static final int DUPLICATE_OUTPUT = 22, DUPLICATION_GET_DESC = 7;
    private static final int ACQUIRE_FRAME = 8, GET_DIRTY_RECTS = 9, GET_MOVE_RECTS = 10, RELEASE_FRAME = 14;
    // Changes smaller than this share of the screen wait (up to REFRESH_MS) before the average is recomputed.
    private static final double SMALL_CHANGE = 0.005;
    private static final long REFRESH_MS = 250;
    private static final int CREATE_TEXTURE = 5, CREATE_VIEW = 7;
    private static final int MAP = 14, UNMAP = 15, COPY_REGION = 46, GENERATE_MIPS = 54;

    // JNA caches libraries weakly. Keep both modules alive while Windows can call
    // into them through COM vtables or driver threads, including after a session closes.
    private static final NativeLibrary DXGI = NativeLibrary.getInstance("dxgi");
    private static final NativeLibrary D3D11 = NativeLibrary.getInstance("d3d11");

    private final ArrayDeque<Pointer> resources = new ArrayDeque<>();
    private final Memory frameInfo = new Memory(48);
    private final Memory mappedResource = new Memory(Native.POINTER_SIZE + 8);
    private final PointerByReference frameResource = new PointerByReference();
    private final PointerByReference frameTexture = new PointerByReference();
    private Pointer duplication, context, mipTexture, view, staging;
    private final Memory box = new Memory(24), needed = new Memory(4);
    private Memory rects = new Memory(4096);
    private int lastMip, width, height;
    private boolean frameHeld, primed;
    private long pendingArea, processedAt;

    static WindowsDesktopLight open(Rectangle bounds, double scaleX, double scaleY)
    {
        WindowsDesktopLight capture = new WindowsDesktopLight();
        try
        {
            capture.initialize(bounds, scaleX, scaleY);
            return capture;
        }
        catch (RuntimeException | LinkageError e)
        {
            capture.close();
            throw e;
        }
    }

    private void initialize(Rectangle bounds, double scaleX, double scaleY)
    {
        PointerByReference out = new PointerByReference();
        Memory factoryId = guid(0x770aae78, 0xf26f, 0x4dba, 0xa829253c83d1b387L);
        Memory outputId = guid(0x00cddea8, 0x939b, 0x4b83, 0xa340a685226666ccL);
        Memory outputDesc = new Memory(96);
        Memory duplicationDesc = new Memory(36);
        check(DXGI.getFunction("CreateDXGIFactory1", Function.ALT_CONVENTION)
            .invokeInt(new Object[] {factoryId, out}));
        Pointer factory = keep(out);
        for (int adapterIndex = 0; ; adapterIndex++)
        {
            int result = call(factory, ENUM_ADAPTERS, adapterIndex, out);
            if (result == DXGI_NOT_FOUND) break;
            check(result);
            Pointer adapter = out.getValue();
            try
            {
                for (int outputIndex = 0; ; outputIndex++)
                {
                    result = call(adapter, ENUM_OUTPUTS, outputIndex, out);
                    if (result == DXGI_NOT_FOUND) break;
                    check(result);
                    Pointer output = out.getValue();
                    try
                    {
                        check(call(output, OUTPUT_GET_DESC, outputDesc));
                        // DXGI reports physical pixels and AWT reports scaled user space. Outputs
                        // that cannot be paired with this monitor use the CPU color sampler.
                        Rectangle physical = new Rectangle(outputDesc.getInt(OUTPUT_RECT),
                            outputDesc.getInt(OUTPUT_RECT + 4),
                            outputDesc.getInt(OUTPUT_RECT + 8) - outputDesc.getInt(OUTPUT_RECT),
                            outputDesc.getInt(OUTPUT_RECT + 12) - outputDesc.getInt(OUTPUT_RECT + 4));
                        if (outputDesc.getInt(OUTPUT_ATTACHED) == 0
                            || !DesktopOutputMatch.matches(physical, bounds, scaleX, scaleY)) continue;
                        check(call(output, QUERY_INTERFACE, outputId, out));
                        Pointer output1 = keep(out);
                        PointerByReference deviceOut = new PointerByReference();
                        PointerByReference contextOut = new PointerByReference();
                        check(D3D11.getFunction("D3D11CreateDevice", Function.ALT_CONVENTION)
                            .invokeInt(new Object[] {adapter, 0, null, D3D11_CREATE_DEVICE_BGRA_SUPPORT, null, 0,
                                D3D11_SDK_VERSION, deviceOut, null, contextOut}));
                        Pointer device = keep(deviceOut);
                        context = keep(contextOut);
                        check(call(output1, DUPLICATE_OUTPUT, device, out));
                        duplication = keep(out);
                        invoke(duplication, DUPLICATION_GET_DESC, duplicationDesc);
                        width = duplicationDesc.getInt(0);
                        height = duplicationDesc.getInt(4);
                        if (width <= 0 || height <= 0 || duplicationDesc.getInt(16) != BGRA8)
                            throw new IllegalStateException("Unsupported desktop texture");
                        lastMip = 31 - Integer.numberOfLeadingZeros(Math.max(width, height));
                        mipTexture = texture(device, width, height, 0, USAGE_DEFAULT,
                            BIND_SHADER_RESOURCE | BIND_RENDER_TARGET, 0, GENERATE_MIPMAPS);
                        check(call(device, CREATE_VIEW, mipTexture, null, out));
                        view = keep(out);
                        staging = texture(device, 1, 1, 1, USAGE_STAGING, 0, CPU_ACCESS_READ, 0);
                        return;
                    }
                    finally { release(output); }
                }
            }
            finally { release(adapter); }
        }
        throw new IllegalStateException("No DXGI output matching " + bounds);
    }

    /** RGB, or -1 when no new desktop pixels arrived within the wait. */
    int capture()
    {
        // Release immediately before acquiring again so DXGI can track dirty regions
        // during the pause instead of copying each desktop update into the shared surface.
        check(releaseFrame());
        int result = call(duplication, ACQUIRE_FRAME, 75, frameInfo, frameResource);
        if (result == DXGI_WAIT_TIMEOUT) return -1;
        check(result);
        frameHeld = true;
        Pointer resource = frameResource.getValue();
        try
        {
            if (frameInfo.getLong(0) == 0) return -1; // pointer-only update
            check(call(resource, QUERY_INTERFACE, TextureId.VALUE, frameTexture));
            Pointer texture = frameTexture.getValue();
            try
            {
                if (!copyChanges(texture, frameInfo.getInt(40))) return -1;
                pendingArea = 0;
                processedAt = System.nanoTime();
                invoke(context, GENERATE_MIPS, view);
                invoke(context, COPY_REGION, staging, 0, 0, 0, 0, mipTexture, lastMip, null);
                check(call(context, MAP, staging, 0, MAP_READ, 0, mappedResource));
                try
                {
                    return mappedResource.getPointer(0).getInt(0) & 0xFFFFFF;
                }
                finally { invoke(context, UNMAP, staging, 0); }
            }
            finally { release(texture); }
        }
        finally { release(resource); }
    }

    /**
     * Brings the working texture up to date, copying only the regions Windows says changed (the texture keeps the rest
     * from earlier frames, so the result is identical to a full copy). Falls back to a full copy for the first frame,
     * moved regions or any trouble. False when the change was too small to be worth recomputing the average yet.
     */
    private boolean copyChanges(Pointer texture, int metadataSize)
    {
        if (primed && metadataSize > 0)
        {
            if (rects.size() < metadataSize) rects = new Memory(metadataSize);
            int moves = call(duplication, GET_MOVE_RECTS, (int) rects.size(), rects, needed);
            if (moves >= 0 && needed.getInt(0) == 0
                && call(duplication, GET_DIRTY_RECTS, (int) rects.size(), rects, needed) >= 0)
            {
                int count = needed.getInt(0) / 16;
                long area = 0;
                for (int i = 0; i < count; i++)
                {
                    int left = Math.max(0, rects.getInt(i * 16L)), top = Math.max(0, rects.getInt(i * 16L + 4));
                    int right = Math.min(width, rects.getInt(i * 16L + 8)), bottom = Math.min(height, rects.getInt(i * 16L + 12));
                    if (right <= left || bottom <= top) continue;
                    int[] fields = {left, top, 0, right, bottom, 1};
                    box.write(0, fields, 0, 6);
                    invoke(context, COPY_REGION, mipTexture, 0, left, top, 0, texture, 0, box);
                    area += (long) (right - left) * (bottom - top);
                }
                pendingArea += area;
                return pendingArea >= SMALL_CHANGE * width * height
                    || (System.nanoTime() - processedAt) / 1_000_000L >= REFRESH_MS;
            }
        }
        invoke(context, COPY_REGION, mipTexture, 0, 0, 0, 0, texture, 0, null);
        primed = true;
        return true;
    }

    private int releaseFrame()
    {
        if (!frameHeld) return 0;
        frameHeld = false;
        return call(duplication, RELEASE_FRAME);
    }

    private static final class TextureId
    {
        static final Memory VALUE = guid(0x6f15aaf2, 0xd208, 0x4e89, 0x9ab4489535d34f9cL);
    }

    private Pointer texture(Pointer device, int width, int height, int levels, int usage,
                            int bind, int access, int misc)
    {
        Memory descriptor = new Memory(44);
        int[] fields = {width, height, levels, 1, BGRA8, 1, 0, usage, bind, access, misc};
        descriptor.write(0, fields, 0, fields.length);
        PointerByReference out = new PointerByReference();
        check(call(device, CREATE_TEXTURE, descriptor, null, out));
        return keep(out);
    }

    private static Memory guid(int first, int second, int third, long tail)
    {
        Memory memory = new Memory(16);
        memory.setInt(0, first);
        memory.setShort(4, (short) second);
        memory.setShort(6, (short) third);
        for (int i = 0; i < 8; i++) memory.setByte(8 + i, (byte) (tail >>> (56 - i * 8)));
        return memory;
    }

    private Pointer keep(PointerByReference pointer)
    {
        Pointer value = pointer.getValue();
        resources.push(value);
        return value;
    }

    private static void check(int hresult)
    {
        if (hresult < 0) throw new IllegalStateException("DXGI/D3D11 HRESULT 0x" + Integer.toHexString(hresult));
    }

    private static Function method(Pointer object, int index)
    {
        return Function.getFunction(object.getPointer(0).getPointer((long) index * Native.POINTER_SIZE),
            Function.ALT_CONVENTION);
    }

    private static Object[] arguments(Pointer object, Object[] parameters)
    {
        Object[] args = new Object[parameters.length + 1];
        args[0] = object;
        System.arraycopy(parameters, 0, args, 1, parameters.length);
        return args;
    }

    private static int call(Pointer object, int index, Object... args)
    {
        return method(object, index).invokeInt(arguments(object, args));
    }

    private static void invoke(Pointer object, int index, Object... args)
    {
        method(object, index).invokeVoid(arguments(object, args));
    }

    private static void release(Pointer object)
    {
        call(object, RELEASE);
    }

    @Override public void close()
    {
        releaseFrame();
        while (!resources.isEmpty()) release(resources.pop());
    }
}

