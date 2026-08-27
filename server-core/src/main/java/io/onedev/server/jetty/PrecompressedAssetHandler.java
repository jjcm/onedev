package io.onedev.server.jetty;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.GZIPOutputStream;
import java.util.zip.Deflater;

import javax.servlet.ServletException;
import javax.servlet.ServletOutputStream;
import javax.servlet.WriteListener;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpServletResponseWrapper;

import org.eclipse.jetty.server.Handler;
import org.eclipse.jetty.server.Request;
import org.eclipse.jetty.server.handler.HandlerWrapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.aayushatharva.brotli4j.Brotli4jLoader;
import com.aayushatharva.brotli4j.encoder.Encoder;

/**
 * Serves immutable versioned assets (urls containing "-ver-") from an
 * in-memory cache of max-compression payloads. Content is compressed once
 * with brotli at high quality (or gzip at best compression for clients
 * without brotli support) instead of being re-gzipped at default level on
 * every request. Since these urls embed a content hash, cached entries never
 * go stale.
 */
public class PrecompressedAssetHandler extends HandlerWrapper {

	private static final Logger logger = LoggerFactory.getLogger(PrecompressedAssetHandler.class);

	private static final String VERSION_MARKER = "-ver-";

	private static final long MAX_CACHE_BYTES = 128 * 1024 * 1024;

	private static final int MIN_COMPRESS_SIZE = 256;

	private static final boolean brotliAvailable;

	static {
		boolean available = false;
		try {
			Brotli4jLoader.ensureAvailability();
			available = true;
		} catch (Throwable t) {
			logger.warn("Brotli native library unavailable, falling back to gzip for precompressed assets");
		}
		brotliAvailable = available;
	}

	private static class Entry {
		final byte[] content;
		final String contentType;
		final String cacheControl;
		final String lastModified;

		Entry(byte[] content, String contentType, String cacheControl, String lastModified) {
			this.content = content;
			this.contentType = contentType;
			this.cacheControl = cacheControl;
			this.lastModified = lastModified;
		}
	}

	private final Map<String, Entry> cache = new ConcurrentHashMap<>();

	private final AtomicLong cacheBytes = new AtomicLong();

	public PrecompressedAssetHandler(Handler handler) {
		setHandler(handler);
	}

	@Override
	public void handle(String target, Request baseRequest, HttpServletRequest request, HttpServletResponse response)
			throws IOException, ServletException {
		if (!"GET".equals(request.getMethod())
				|| target == null || !target.contains(VERSION_MARKER)
				|| request.getHeader("Range") != null) {
			return;
		}
		String acceptEncoding = request.getHeader("Accept-Encoding");
		if (acceptEncoding == null)
			return;
		String encoding;
		if (brotliAvailable && acceptEncoding.contains("br"))
			encoding = "br";
		else if (acceptEncoding.contains("gzip"))
			encoding = "gzip";
		else
			return;

		String key = target + ":" + encoding;
		Entry entry = cache.get(key);
		if (entry == null) {
			CapturingResponse capture = new CapturingResponse(response);
			super.handle(target, baseRequest, request, capture);
			if (capture.getStatus() != HttpServletResponse.SC_OK || !baseRequest.isHandled())
				return;
			byte[] raw = capture.getBody();
			if (raw.length < MIN_COMPRESS_SIZE) {
				writeUncompressed(response, capture, raw);
				return;
			}
			byte[] compressed = compress(raw, encoding);
			entry = new Entry(compressed, capture.getContentType(),
					capture.getHeader("Cache-Control"), capture.getHeader("Last-Modified"));
			if (cacheBytes.get() + compressed.length <= MAX_CACHE_BYTES) {
				if (cache.putIfAbsent(key, entry) == null)
					cacheBytes.addAndGet(compressed.length);
			}
			write(response, entry, encoding);
			return;
		}
		baseRequest.setHandled(true);
		write(response, entry, encoding);
	}

	private void writeUncompressed(HttpServletResponse response, CapturingResponse capture, byte[] raw)
			throws IOException {
		if (capture.getContentType() != null)
			response.setContentType(capture.getContentType());
		response.setContentLength(raw.length);
		response.getOutputStream().write(raw);
	}

	private void write(HttpServletResponse response, Entry entry, String encoding) throws IOException {
		if (entry.contentType != null)
			response.setContentType(entry.contentType);
		if (entry.cacheControl != null)
			response.setHeader("Cache-Control", entry.cacheControl);
		if (entry.lastModified != null)
			response.setHeader("Last-Modified", entry.lastModified);
		response.setHeader("Content-Encoding", encoding);
		response.setHeader("Vary", "Accept-Encoding");
		response.setContentLength(entry.content.length);
		response.getOutputStream().write(entry.content);
	}

	private byte[] compress(byte[] raw, String encoding) throws IOException {
		if ("br".equals(encoding)) {
			Encoder.Parameters params = new Encoder.Parameters().setQuality(11);
			return Encoder.compress(raw, params);
		} else {
			ByteArrayOutputStream baos = new ByteArrayOutputStream(raw.length / 3 + 64);
			try (GZIPOutputStream gzip = new GZIPOutputStream(baos) {{
				def.setLevel(Deflater.BEST_COMPRESSION);
			}}) {
				gzip.write(raw);
			}
			return baos.toByteArray();
		}
	}

	private static class CapturingResponse extends HttpServletResponseWrapper {

		private final ByteArrayOutputStream body = new ByteArrayOutputStream();

		private ServletOutputStream outputStream;

		private PrintWriter writer;

		CapturingResponse(HttpServletResponse response) {
			super(response);
		}

		byte[] getBody() throws IOException {
			if (writer != null)
				writer.flush();
			return body.toByteArray();
		}

		@Override
		public ServletOutputStream getOutputStream() {
			if (outputStream == null) {
				outputStream = new ServletOutputStream() {

					@Override
					public boolean isReady() {
						return true;
					}

					@Override
					public void setWriteListener(WriteListener writeListener) {
					}

					@Override
					public void write(int b) {
						body.write(b);
					}

					@Override
					public void write(byte[] b, int off, int len) {
						body.write(b, off, len);
					}

				};
			}
			return outputStream;
		}

		@Override
		public PrintWriter getWriter() throws IOException {
			if (writer == null)
				writer = new PrintWriter(new java.io.OutputStreamWriter(getOutputStream(),
						getCharacterEncoding() != null ? getCharacterEncoding() : "UTF-8"));
			return writer;
		}

		@Override
		public void setContentLength(int len) {
		}

		@Override
		public void setContentLengthLong(long len) {
		}

		@Override
		public void flushBuffer() {
		}

	}

}
