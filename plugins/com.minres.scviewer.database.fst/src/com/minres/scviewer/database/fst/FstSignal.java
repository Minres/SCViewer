/*******************************************************************************
 * Copyright (c) 2015-2026 MINRES Technologies GmbH and others.
 *
 * SPDX-License-Identifier: EPL-1.0
 *
 * Contributors:
 *     MINRES Technologies GmbH - initial API and implementation
 *******************************************************************************/
package com.minres.scviewer.database.fst;

import com.minres.scviewer.database.DirectionType;
import com.minres.scviewer.database.DoubleVal;
import com.minres.scviewer.database.EventEntry;
import com.minres.scviewer.database.EventList;
import com.minres.scviewer.database.HierNode;
import com.minres.scviewer.database.IEvent;
import com.minres.scviewer.database.IEventList;
import com.minres.scviewer.database.IWaveform;
import com.minres.scviewer.database.LazyValue;
import com.minres.scviewer.database.WaveformType;

public class FstSignal<T extends IEvent> extends HierNode implements IWaveform {

	private final FstDbLoader loader;

	private final int direction;

	private final int id;

	private final String fullName;

	private final int width;

	private final LazyValue<IEventList> values;

	private final int type;
	
	public FstSignal(FstDbLoader loader, String name) {
		this(loader, 0, name, 0, 0, 1);
	}

	public FstSignal(FstDbLoader loader, int id, String name) {
		this(loader, id, name, 0, 0,1);
	}

	public FstSignal(FstDbLoader loader, int id, String name, int type, int direction, int width) {
		super(name);
		fullName=name;
		this.loader=loader;
		this.id=id;
		this.direction = direction;
		this.width=width;
		this.values=new LazyValue<>();
		this.type = type;
	}

	public FstSignal(FstSignal<T> o, int id, String name) {
		super(name);
		fullName=name;
		this.loader=o.loader;
		this.id=id;
		this.direction = 0;
		this.width=o.width;
		this.values=o.values;
		this.type = o.type;
	}

	@Override
	public String getFullName() {
		return fullName;
	}

	@Override
	public long getId() {
		return id;
	}

	@Override
	public IEventList getEvents() {
		if(isRealType(type))
	        return values.get(() -> {
	            EventList loaded = new EventList();
	            loader.getRealEvents(id, width, loaded);
	            return loaded;
	        });
		else
        return values.get(() -> {
            EventList loaded = new EventList();
            loader.getEvents(id, width, loaded);
            return loaded;
        });
	}

	@Override
	public IEvent[] getEventsAtTime(long time) {
		return getEvents().get(time);
	}

	@Override
	public IEvent[] getEventsBeforeTime(long time) {
		EventEntry e = getEvents().floorEntry(time);
		if(e==null)
			return new IEvent[] {};
		else
			return e.events;
	}

	@Override
	public boolean isSame(IWaveform other) {
		return( other instanceof FstSignal<?> && this.getId() == other.getId());
	}

	@Override
	public WaveformType getType() {
		return WaveformType.SIGNAL;
	}

	@Override
	public int getRowCount() {
		return 1;
	}

	@Override
	public int getWidth() {
		return width;
	}

	static boolean isRealType(int type) {
		return type == 3 || type == 4 || type == 20 || type == 29; // real, real parameter, realtime, shortreal
	}

	@Override
	public boolean isBitVector() {
		return !isRealType(type) && width > 0;
	}

	@Override
	public String getKind() {
		return "signal";
	}

	@Override
	public DirectionType getDirection() {
		switch(direction) {
		case 1: return DirectionType.INPUT;
		case 2: return DirectionType.OUTPUT;
		case 3: return DirectionType.INOUT;
		case 4: return DirectionType.BUFFER;
		case 5: return DirectionType.LINKAGE;
		}
		return DirectionType.IMPLICIT;
	}
}
