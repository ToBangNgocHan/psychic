/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by Anubis Client's BorderlessFullscreen (https://github.com/4ldenz/Anubis-client), GPL-3.0-only.
 */

package psychic.systems.modules.misc;

import com.mojang.blaze3d.platform.Window;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWVidMode;
import org.lwjgl.system.MemoryStack;
import psychic.Psychic;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;

import java.nio.IntBuffer;

public class BorderlessFullscreen extends Module {
    private boolean savedWindowedState;
    private int savedX = 100;
    private int savedY = 100;
    private int savedWidth = 1280;
    private int savedHeight = 720;

    public BorderlessFullscreen() {
        super(Categories.Misc, "borderless", "Switches the game window to borderless windowed fullscreen for instant Alt-Tab.", "borderless-fullscreen");
    }

    @Override
    public void onActivate() {
        if (mc == null || mc.getWindow() == null) return;
        applyBorderless(mc.getWindow());
    }

    @Override
    public void onDeactivate() {
        if (mc == null || mc.getWindow() == null) return;
        restoreWindowed(mc.getWindow());
    }

    private void applyBorderless(Window window) {
        try {
            if (window.isFullscreen()) {
                window.toggleFullScreen();
            }

            long handle = window.handle();
            try (MemoryStack stack = MemoryStack.stackPush()) {
                IntBuffer wx = stack.mallocInt(1);
                IntBuffer wy = stack.mallocInt(1);
                IntBuffer ww = stack.mallocInt(1);
                IntBuffer wh = stack.mallocInt(1);
                GLFW.glfwGetWindowPos(handle, wx, wy);
                GLFW.glfwGetWindowSize(handle, ww, wh);

                savedX = wx.get(0);
                savedY = wy.get(0);
                savedWidth = Math.max(640, ww.get(0));
                savedHeight = Math.max(360, wh.get(0));
                savedWindowedState = true;

                long monitor = findMonitorForWindow(savedX + savedWidth / 2, savedY + savedHeight / 2);
                if (monitor == 0L) monitor = GLFW.glfwGetPrimaryMonitor();
                if (monitor == 0L) return;

                GLFWVidMode mode = GLFW.glfwGetVideoMode(monitor);
                if (mode == null) return;

                IntBuffer mx = stack.mallocInt(1);
                IntBuffer my = stack.mallocInt(1);
                GLFW.glfwGetMonitorPos(monitor, mx, my);

                GLFW.glfwSetWindowAttrib(handle, GLFW.GLFW_DECORATED, GLFW.GLFW_FALSE);
                GLFW.glfwSetWindowAttrib(handle, GLFW.GLFW_AUTO_ICONIFY, GLFW.GLFW_FALSE);
                GLFW.glfwSetWindowMonitor(handle, 0L, mx.get(0), my.get(0), mode.width(), mode.height(), GLFW.GLFW_DONT_CARE);
            }
        } catch (Throwable t) {
            Psychic.LOG.error("Failed to enable borderless fullscreen", t);
        }
    }

    private void restoreWindowed(Window window) {
        if (!savedWindowedState) return;
        try {
            long handle = window.handle();
            GLFW.glfwSetWindowAttrib(handle, GLFW.GLFW_DECORATED, GLFW.GLFW_TRUE);
            GLFW.glfwSetWindowMonitor(handle, 0L, savedX, savedY, savedWidth, savedHeight, GLFW.GLFW_DONT_CARE);
            savedWindowedState = false;
        } catch (Throwable t) {
            Psychic.LOG.error("Failed to restore windowed mode", t);
        }
    }

    private static long findMonitorForWindow(int centerX, int centerY) {
        var monitors = GLFW.glfwGetMonitors();
        if (monitors == null) return 0L;

        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer mx = stack.mallocInt(1);
            IntBuffer my = stack.mallocInt(1);

            for (int i = 0; i < monitors.limit(); i++) {
                long m = monitors.get(i);
                GLFWVidMode mode = GLFW.glfwGetVideoMode(m);
                if (mode == null) continue;
                GLFW.glfwGetMonitorPos(m, mx, my);
                int x = mx.get(0);
                int y = my.get(0);
                if (centerX >= x && centerX < x + mode.width() && centerY >= y && centerY < y + mode.height()) {
                    return m;
                }
            }
        }

        return 0L;
    }
}
