package dev.orbit.cosmetic.client.video;

import com.mojang.blaze3d.pipeline.RenderTarget;
//? if >=1.21.5 {
import com.mojang.blaze3d.systems.RenderSystem;
//? if >=26.3 {
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.textures.GpuTexture;
//?} else {
/*import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.textures.GpuTexture;
*///?}
//?} else {
/*import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;
*///?}

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Reads the game's picture back from the graphics card without waiting for it: a frame is copied on the card, and
 * arrives in memory a frame or two later. Few pictures are on their way at once; when the card or the encoder cannot
 * keep up, frames are left out (the recording fills them in). Render thread, except {@link #recycle}.
 */
final class FrameGrabber {
	/** A picture: 4 bytes a pixel (red, green, blue, unused), from the bottom row up. */
	record Frame(byte[] pixels, int width, int height, long number) {
	}

	interface Ready {
		void accept(Frame frame);
	}

	private static final int MAX_PICTURES = 8;
	private static final int MAX_ON_THE_WAY = 4;
	/** Memory of pictures already written, used again. */
	private final ConcurrentLinkedQueue<byte[]> free = new ConcurrentLinkedQueue<>();
	private final java.util.concurrent.atomic.AtomicInteger pictures = new java.util.concurrent.atomic.AtomicInteger();
	private int onTheWay;
	private boolean closed;

	/** The picture has been used: its memory can be written again. Any thread. */
	void recycle(Frame frame) {
		pictures.decrementAndGet();
		free.add(frame.pixels);
	}

	/** Whether there is room for another picture. */
	private boolean hasRoom() {
		return onTheWay < MAX_ON_THE_WAY && pictures.get() < MAX_PICTURES;
	}

	private byte[] memory(int size) {
		byte[] memory = free.poll();
		return memory != null && memory.length == size ? memory : new byte[size];
	}

	private void arrived(ByteBuffer data, int width, int height, long number, Ready ready) {
		byte[] pixels = memory(width * height * 4);
		data.get(0, pixels);
		pictures.incrementAndGet();
		ready.accept(new Frame(pixels, width, height, number));
	}

	//? if >=1.21.5 {
	private final Deque<GpuBuffer> buffers = new ArrayDeque<>();
	private int bufferWidth;
	private int bufferHeight;

	/** Takes the picture as it is now. */
	void grab(RenderTarget target, long number, Ready ready) {
		GpuTexture texture = target.getColorTexture();
		int width = target.width;
		int height = target.height;
		if (closed || texture == null || width <= 0 || height <= 0 || !hasRoom()) {
			return;
		}
		if (width != bufferWidth || height != bufferHeight) {
			buffers.forEach(GpuBuffer::close);
			buffers.clear();
			bufferWidth = width;
			bufferHeight = height;
		}
		GpuBuffer buffer = buffers.poll();
		if (buffer == null) {
			//? if >=1.21.11 {
			long size = (long) width * height * 4;
			//?} else
			/*int size = width * height * 4;*/
			buffer = RenderSystem.getDevice().createBuffer(() -> "Orbit recording", GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, size);
		}
		GpuBuffer into = buffer;
		onTheWay++;
		//? if >=26.4 {
		/*// Since 26.4 the copy has no callback: a task waits for it behind a fence, as the game's screenshots do.
		RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(texture, into, 0, 0);
		RenderSystem.queueFencedTask(() -> {
		*///?} else {
		RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(texture, into, 0, () -> {
		//?}
			onTheWay--;
			if (!closed) {
				//? if >=26.2 {
				try (var view = into.map(true, false)) {
				//?} else
				/*try (var view = RenderSystem.getDevice().createCommandEncoder().mapBuffer(into, true, false)) {*/
					arrived(view.data(), width, height, number, ready);
				}
			}
			if (closed || width != bufferWidth || height != bufferHeight) {
				into.close();
			} else {
				buffers.add(into);
			}
		//? if >=26.4 {
		/*});
		*///?} else {
		}, 0);
		//?}
	}

	/** Looks for pictures that have arrived. */
	void poll() {
		// Minecraft calls back by itself.
	}

	void close() {
		closed = true;
		buffers.forEach(GpuBuffer::close);
		buffers.clear();
		free.clear();
	}
	//?} else {
	/*private record Pending(int buffer, long fence, int width, int height, long number, Ready ready) {
	}

	private final Deque<Pending> pending = new ArrayDeque<>();
	private final Deque<Integer> buffers = new ArrayDeque<>();
	private int bufferWidth;
	private int bufferHeight;

	/^* Takes the picture as it is now. ^/
	void grab(RenderTarget target, long number, Ready ready) {
		int width = target.width;
		int height = target.height;
		if (closed || width <= 0 || height <= 0 || !hasRoom()) {
			return;
		}
		if (width != bufferWidth || height != bufferHeight) {
			buffers.forEach(GL15::glDeleteBuffers);
			buffers.clear();
			bufferWidth = width;
			bufferHeight = height;
		}
		int oldRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
		int oldPack = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
		int oldRow = GL11.glGetInteger(GL11.GL_PACK_ROW_LENGTH);
		int oldSkipRows = GL11.glGetInteger(GL11.GL_PACK_SKIP_ROWS);
		int oldSkipPixels = GL11.glGetInteger(GL11.GL_PACK_SKIP_PIXELS);
		int oldAlignment = GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT);
		Integer buffer = buffers.poll();
		if (buffer == null) {
			buffer = GL15.glGenBuffers();
			GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, buffer);
			GL15.glBufferData(GL21.GL_PIXEL_PACK_BUFFER, (long) width * height * 4, GL15.GL_STREAM_READ);
		} else {
			GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, buffer);
		}
		GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, target.frameBufferId);
		GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, 0);
		GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, 0);
		GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS, 0);
		GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 4);
		GL11.glReadPixels(0, 0, width, height, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, 0L);
		long fence = GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
		GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, oldRow);
		GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, oldSkipRows);
		GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS, oldSkipPixels);
		GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, oldAlignment);
		GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, oldPack);
		GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, oldRead);
		onTheWay++;
		pending.add(new Pending(buffer, fence, width, height, number, ready));
	}

	/^* Looks for pictures that have arrived. ^/
	void poll() {
		while (!pending.isEmpty()) {
			Pending first = pending.peek();
			int state = GL32.glClientWaitSync(first.fence, 0, 0);
			if (state == GL32.GL_TIMEOUT_EXPIRED) {
				return;
			}
			pending.poll();
			onTheWay--;
			GL32.glDeleteSync(first.fence);
			if (!closed && state != GL32.GL_WAIT_FAILED) {
				int oldPack = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
				GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, first.buffer);
				ByteBuffer data = GL15.glMapBuffer(GL21.GL_PIXEL_PACK_BUFFER, GL15.GL_READ_ONLY);
				if (data != null) {
					arrived(data, first.width, first.height, first.number, first.ready);
					GL15.glUnmapBuffer(GL21.GL_PIXEL_PACK_BUFFER);
				}
				GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, oldPack);
			}
			if (closed || first.width != bufferWidth || first.height != bufferHeight) {
				GL15.glDeleteBuffers(first.buffer);
			} else {
				buffers.add(first.buffer);
			}
		}
	}

	void close() {
		closed = true;
		buffers.forEach(GL15::glDeleteBuffers);
		buffers.clear();
		for (Pending left : pending) {
			GL32.glDeleteSync(left.fence);
			GL15.glDeleteBuffers(left.buffer);
		}
		pending.clear();
		free.clear();
	}
	*///?}
}
