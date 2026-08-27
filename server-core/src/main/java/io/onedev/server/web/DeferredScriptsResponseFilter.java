package io.onedev.server.web;

import java.util.ArrayList;
import java.util.List;

import org.apache.wicket.response.filter.IResponseFilter;
import org.apache.wicket.util.string.AppendingStringBuffer;

/**
 * Moves script tags rendered inside the document head to the end of body, so
 * the browser can parse and paint the server-rendered document without
 * blocking on script downloads. Script order is preserved, and scripts still
 * execute before DOMContentLoaded, so dom-ready callbacks are unaffected.
 */
public class DeferredScriptsResponseFilter implements IResponseFilter {

	@Override
	public AppendingStringBuffer filter(AppendingStringBuffer responseBuffer) {
		int headClose = responseBuffer.indexOf("</head>");
		int bodyClose = responseBuffer.lastIndexOf("</body>");
		if (headClose == -1 || bodyClose == -1 || !looksLikeHtmlDocument(responseBuffer))
			return responseBuffer;

		String head = responseBuffer.substring(0, headClose);
		List<String> scripts = new ArrayList<>();
		StringBuilder newHead = new StringBuilder(head.length());
		int pos = 0;
		while (true) {
			int scriptStart = head.indexOf("<script", pos);
			if (scriptStart == -1) {
				newHead.append(head, pos, head.length());
				break;
			}
			int scriptEnd = head.indexOf("</script>", scriptStart);
			if (scriptEnd == -1) {
				newHead.append(head, pos, head.length());
				break;
			}
			scriptEnd += "</script>".length();
			newHead.append(head, pos, scriptStart);
			scripts.add(head.substring(scriptStart, scriptEnd));
			pos = scriptEnd;
		}

		if (scripts.isEmpty())
			return responseBuffer;

		String rest = responseBuffer.substring(headClose);
		int restBodyClose = rest.lastIndexOf("</body>");

		StringBuilder result = new StringBuilder(responseBuffer.length());
		result.append(newHead);
		result.append(rest, 0, restBodyClose);
		for (String script : scripts)
			result.append(script).append('\n');
		result.append(rest, restBodyClose, rest.length());

		responseBuffer.clear();
		responseBuffer.append(result);
		return responseBuffer;
	}

	private boolean looksLikeHtmlDocument(AppendingStringBuffer buffer) {
		int limit = Math.min(buffer.length(), 512);
		String start = buffer.substring(0, limit).toLowerCase();
		return start.contains("<!doctype html") || start.contains("<html");
	}

}
