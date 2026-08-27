package io.onedev.server.web.asset.jsjoda;

import io.onedev.server.web.page.base.BaseDependentResourceReference;
import io.onedev.server.web.resourcebundle.ResourceBundle;

@ResourceBundle
public class JsJodaResourceReference extends BaseDependentResourceReference {

	private static final long serialVersionUID = 1L;

	public JsJodaResourceReference() {
		super(JsJodaResourceReference.class, "js-joda.min.js");
	}

}
