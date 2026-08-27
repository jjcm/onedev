package io.onedev.server.web.asset.snapsvg;

import org.apache.wicket.request.resource.JavaScriptResourceReference;
import io.onedev.server.web.resourcebundle.ResourceBundle;

@ResourceBundle
public class SnapSvgResourceReference extends JavaScriptResourceReference {

	private static final long serialVersionUID = 1L;
	
	public SnapSvgResourceReference() {
		super(SnapSvgResourceReference.class, "snap.svg-min.js");
	}

}
