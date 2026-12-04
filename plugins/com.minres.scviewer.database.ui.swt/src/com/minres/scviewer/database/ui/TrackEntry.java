/*******************************************************************************
 * Copyright (c) 2015-2026 MINRES Technologies GmbH and others.
 *
 * SPDX-License-Identifier: EPL-1.0
 *
 * Contributors:
 *     MINRES Technologies GmbH - initial API and implementation
 *******************************************************************************/
package com.minres.scviewer.database.ui;


import java.util.ArrayList;
import java.util.List;

import com.minres.scviewer.database.EmptyWaveform;
import com.minres.scviewer.database.IWaveform;
import com.minres.scviewer.database.WaveformType;

public class TrackEntry {
	public enum HierState { 
		NONE, CLOSED, OPENED
	}

	public enum ValueDisplay {
		DEFAULT, BINARY, SIGNED, UNSIGNED, TIME

	}

	public enum WaveDisplay {
		DEFAULT, STEP_WISE, CONTINOUS, VALUES
	}

	IWaveformStyleProvider styleProvider = null;

	final public IWaveform waveform;
	
	private final boolean bitVector;

	public int vOffset=0;
	
	public int height=0;

	public boolean selected=false;
	
	public HierState hierState=HierState.NONE;

	public List<TrackEntry> waveforms = new ArrayList<>();

	public String currentValue="";
	
	public ValueDisplay valueDisplay = ValueDisplay.DEFAULT;
	
	public WaveDisplay waveDisplay = WaveDisplay.DEFAULT;

	private String alias;

	/** A display-only name belonging to this track, independent of the recording. */
	public String getAlias() {
		return alias;
	}

	public void setAlias(String alias) {
		this.alias = alias == null || alias.isBlank() ? null : alias;
	}

	public String getDisplayName() {
		return alias != null ? alias : waveform == null ? "" : waveform.getDisplayName();
	}
	
	public TrackEntry() {
		this.waveform = null;
		this.bitVector = false;
		this.styleProvider=null;
	}

	public TrackEntry(IWaveform waveform, IWaveformStyleProvider styleProvider) {
		this.waveform = waveform;
		this.bitVector = isBitVector(waveform);
		this.styleProvider=styleProvider;
		this.hierState = isExpandable() ? HierState.CLOSED : HierState.NONE;
	}

	public TrackEntry(TrackEntry[] waveform, IWaveformStyleProvider styleProvider) {
		this(new EmptyWaveform(), styleProvider);
		this.hierState = HierState.CLOSED;
		for (TrackEntry iWaveform : waveform) {
			waveforms.add(iWaveform);
		}
	}

	/** A group retains its header when expanded. Children are ordinary tracks or groups. */
	public static TrackEntry group(String name, List<TrackEntry> children, IWaveformStyleProvider styles) {
		TrackEntry group = new TrackEntry(children.toArray(new TrackEntry[0]), styles);
		group.waveform.setName(name);
		group.hierState = HierState.OPENED;
		return group;
	}

	public boolean isGroup() {
		return waveform instanceof EmptyWaveform && waveform.getType() == WaveformType.EMPTY && hierState != HierState.NONE;
	}

	public boolean isBitVector() {
		return bitVector;
	}

	public boolean isRealSignal() {
		return waveform != null && waveform.getType() == WaveformType.SIGNAL && !waveform.isBitVector();
	}

	public boolean supportsValueDisplay(ValueDisplay display) {
		return isRealSignal() ? display == ValueDisplay.DEFAULT || display == ValueDisplay.TIME
				: isBitVector() && display != ValueDisplay.TIME;
	}

	public boolean supportsWaveDisplay(WaveDisplay display) {
		return isRealSignal() ? display != WaveDisplay.DEFAULT : isBitVector() && display != WaveDisplay.VALUES;
	}

    private static boolean isBitVector(IWaveform waveform) {
        return waveform != null && waveform.getWidth() > 1 && waveform.isBitVector();
    }

	public boolean isExpandable() {
		return isGroup() || isBitVector() || (isTransactionStream() && waveform.getChildNodes().stream()
				.anyMatch(child -> child instanceof IWaveform generator && generator.getType() == WaveformType.GENERATOR));
	}

	public boolean isTransactionStream() {
		return waveform != null && waveform.getType() == WaveformType.STREAM;
	}

	/** Create child tracks lazily, preserving their display settings on collapse. */
	public void setExpanded(boolean expanded) {
		if (!isExpandable()) return;
		if (expanded && isBitVector() && waveforms.isEmpty()) {
			for (int bit = waveform.getWidth() - 1; bit >= 0; bit--)
				waveforms.add(new TrackEntry(new BitWaveform(waveform, bit), styleProvider));
		}
		if (expanded && isTransactionStream() && waveforms.isEmpty()) {
			for (var child : waveform.getChildNodes())
				if (child instanceof IWaveform generator && generator.getType() == WaveformType.GENERATOR)
					waveforms.add(new TrackEntry(generator, styleProvider));
		}
		hierState = expanded ? HierState.OPENED : HierState.CLOSED;
	}

	/** Returns the actual sibling list owning this entry, including collapsed groups. */
	public static List<TrackEntry> siblingsOf(List<TrackEntry> roots, TrackEntry track) {
		if (roots.stream().anyMatch(entry -> entry == track)) return roots;
		for (TrackEntry entry : roots) {
			if (!entry.isExpandable()) continue;
			List<TrackEntry> siblings = siblingsOf(entry.waveforms, track);
			if (siblings != null) return siblings;
		}
		return null;
	}

	/** Group only siblings, so selecting a group and its descendant cannot create a cycle. */
	public static List<TrackEntry> groupingSiblings(List<TrackEntry> roots, List<TrackEntry> selected) {
		if (selected.isEmpty()) return null;
		List<TrackEntry> siblings = siblingsOf(roots, selected.get(0));
		return siblings != null && selected.stream().allMatch(track -> siblingsOf(roots, track) == siblings)
				? siblings : null;
	}

	public static TrackEntry groupTracks(List<TrackEntry> roots, List<TrackEntry> selected,
			String name, IWaveformStyleProvider styles) {
		List<TrackEntry> siblings = groupingSiblings(roots, selected);
		if (siblings == null) return null;
		List<TrackEntry> members = siblings.stream()
				.filter(entry -> selected.stream().anyMatch(track -> track == entry)).toList();
		TrackEntry owner = parentOf(roots, siblings);
		if (owner != null && (owner.isBitVector() || owner.isTransactionStream())) {
			List<TrackEntry> copies = new ArrayList<>();
			for (TrackEntry member : members) {
				TrackEntry copy = new TrackEntry(member.waveform, styles);
				copy.valueDisplay = member.valueDisplay;
				copy.waveDisplay = member.waveDisplay;
				copy.setAlias(member.getAlias());
				copies.add(copy);
			}
			TrackEntry group = group(name, copies, styles);
			List<TrackEntry> destination = siblingsOf(roots, owner);
			destination.add(destination.indexOf(owner) + 1, group);
			return group;
		}
		int index = siblings.indexOf(members.get(0));
		TrackEntry group = group(name, members, styles);
		siblings.removeAll(members);
		siblings.add(index, group);
		return group;
	}

	/** Find the display parent owning a particular child list. */
	private static TrackEntry parentOf(List<TrackEntry> roots, List<TrackEntry> children) {
		for (TrackEntry entry : roots) {
			if (entry.waveforms == children) return entry;
			TrackEntry parent = parentOf(entry.waveforms, children);
			if (parent != null) return parent;
		}
		return null;
	}

	public static boolean ungroupTracks(List<TrackEntry> roots, TrackEntry group) {
		List<TrackEntry> siblings = siblingsOf(roots, group);
		if (!group.isGroup() || siblings == null) return false;
		int index = siblings.indexOf(group);
		siblings.remove(index);
		siblings.addAll(index, group.waveforms);
		return true;
	}

	/** Remove selected entries from their owning lists, leaving empty group headers intact. */
	public static void removeTracks(List<TrackEntry> roots, List<TrackEntry> selected) {
		for (TrackEntry track : new ArrayList<>(selected)) {
			track.selected = false;
			List<TrackEntry> siblings = siblingsOf(roots, track);
			if (siblings == null) continue;
			for (int index = 0; index < siblings.size(); index++) {
				if (siblings.get(index) == track) {
					siblings.remove(index);
					break;
				}
			}
		}
	}

	public static List<TrackEntry> visibleTracks(List<TrackEntry> roots) {
		List<TrackEntry> result = new ArrayList<>();
		for (TrackEntry entry : roots) {
			result.add(entry);
			if (entry.hierState == HierState.OPENED)
				result.addAll(visibleTracks(entry.waveforms));
		}
		return result;
	}

	@Override
    public boolean equals(Object obj) {
		if(obj instanceof TrackEntry){
			TrackEntry o = (TrackEntry) obj;
			return waveform==o.waveform && vOffset==o.vOffset;
		}
		return false;
	}
	
}
