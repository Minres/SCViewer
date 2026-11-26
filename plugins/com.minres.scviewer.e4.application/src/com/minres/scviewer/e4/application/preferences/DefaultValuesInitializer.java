/*******************************************************************************
 * Copyright (c) 2015-2023 MINRES Technologies GmbH and others.
 *
 * SPDX-License-Identifier: EPL-1.0
 *
 * Contributors:
 *     MINRES Technologies GmbH - initial API and implementation
 *******************************************************************************/
package com.minres.scviewer.e4.application.preferences;

import org.eclipse.core.runtime.preferences.AbstractPreferenceInitializer;
import org.eclipse.core.runtime.preferences.DefaultScope;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.InstanceScope;
import com.minres.scviewer.e4.application.internal.theme.ViewerTheme;
import org.osgi.framework.FrameworkUtil;


/**
 * The Class DefaultValuesInitializer.
 */
public class DefaultValuesInitializer extends AbstractPreferenceInitializer {

	/* (non-Javadoc)
	 * @see org.eclipse.core.runtime.preferences.AbstractPreferenceInitializer#initializeDefaultPreferences()
	 */
	@Override
	public void initializeDefaultPreferences() {
		IEclipsePreferences store = DefaultScope.INSTANCE.getNode(FrameworkUtil.getBundle(getClass()).getSymbolicName());
		store.put(PreferenceConstants.THEME, ViewerTheme.LIGHT.id);
		
		store.putBoolean(PreferenceConstants.DATABASE_RELOAD, true);
		store.putBoolean(PreferenceConstants.SHOW_HOVER, true);
		store.putBoolean(PreferenceConstants.SHOW_TX_DETAILS, false);
		store.putInt(PreferenceConstants.TRACK_HEIGHT, 30);
        ViewerTheme.fromId(InstanceScope.INSTANCE.getNode(PreferenceConstants.PREFERENCES_SCOPE)
                .get(PreferenceConstants.THEME, ViewerTheme.LIGHT.id)).applyDefaults(store);

	}

}
