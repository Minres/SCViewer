/*******************************************************************************
 * Copyright (c) 2015-2026 MINRES Technologies GmbH and others.
 *
 * SPDX-License-Identifier: EPL-1.0
 *
 * Contributors:
 *     MINRES Technologies GmbH - initial API and implementation
 *******************************************************************************/
package com.minres.scviewer.database.ui.swt.internal;

import java.beans.PropertyChangeEvent;
import java.beans.PropertyChangeListener;
import java.beans.PropertyChangeSupport;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.Map.Entry;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Collectors;

import org.eclipse.core.runtime.ListenerList;
import org.eclipse.jface.util.LocalSelectionTransfer;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.ISelectionChangedListener;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.SelectionChangedEvent;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CLabel;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.custom.ScrolledComposite;
import org.eclipse.swt.dnd.DND;
import org.eclipse.swt.dnd.DragSource;
import org.eclipse.swt.dnd.DragSourceAdapter;
import org.eclipse.swt.dnd.DragSourceEvent;
import org.eclipse.swt.dnd.DropTarget;
import org.eclipse.swt.dnd.DropTargetAdapter;
import org.eclipse.swt.dnd.DropTargetEvent;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.events.ControlAdapter;
import org.eclipse.swt.events.ControlEvent;
import org.eclipse.swt.events.DisposeListener;
import org.eclipse.swt.events.MouseEvent;
import org.eclipse.swt.events.MouseListener;
import org.eclipse.swt.events.PaintEvent;
import org.eclipse.swt.events.PaintListener;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.graphics.TextLayout;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.Widget;
import org.eclipse.wb.swt.SWTResourceManager;

import com.google.common.collect.Lists;
import com.minres.scviewer.database.BitVector;
import com.minres.scviewer.database.DoubleVal;
import com.minres.scviewer.database.EventEntry;
import com.minres.scviewer.database.EventKind;
import com.minres.scviewer.database.IEvent;
import com.minres.scviewer.database.IEventList;
import com.minres.scviewer.database.IWaveform;
import com.minres.scviewer.database.RelationType;
import com.minres.scviewer.database.WaveformType;
import com.minres.scviewer.database.tx.ITx;
import com.minres.scviewer.database.tx.ITxEvent;
import com.minres.scviewer.database.tx.ITxRelation;
import com.minres.scviewer.database.ui.GotoDirection;
import com.minres.scviewer.database.ui.ICursor;
import com.minres.scviewer.database.ui.IWaveformStyleProvider;
import com.minres.scviewer.database.ui.IWaveformView;
import com.minres.scviewer.database.ui.IWaveformZoom;
import com.minres.scviewer.database.ui.IWaveformviewEventListener;
import com.minres.scviewer.database.ui.TrackEntry;
import com.minres.scviewer.database.ui.WaveformSelection;
import com.minres.scviewer.database.ui.TrackEntry.HierState;
import com.minres.scviewer.database.ui.swt.internal.slider.ZoomBar;

public class WaveformView implements IWaveformView {

	private ListenerList<ISelectionChangedListener> selectionChangedListeners = new ListenerList<>();

	private PropertyChangeSupport pcs;
	
	private List<IWaveformviewEventListener> eventListener = new ArrayList<>();

	private ITx currentTxSelection;

	private ArrayList<TrackEntry> currentWaveformSelection = new ArrayList<>();

	private ScrolledComposite nameListScrolled;

	private ScrolledComposite valueListScrolled;

	private Control namePaneHeader;

	private final Canvas nameList;

	private final Canvas valueList;

	private final Control nameFill;
	
	private final Control valueFill;

	final WaveformCanvas waveformCanvas;

	final ToolTipHandler toolTipHandler;

	private boolean revealSelected = false;
	private boolean layoutInProgress;
	private boolean synchronizingScroll;
	private boolean verticalLayoutQueued;
	private boolean updateQueued;
	private boolean revealAfterUpdate;
	private int nameContentWidth;
	private int valueContentWidth;

	private Composite top;

	protected ObservableList<TrackEntry> streams;

	int selectedMarker = 0;

	private int tracksVerticalHeight;

	private record StreamDropLocation(List<TrackEntry> siblings, TrackEntry before, int y) {}
	private StreamDropLocation streamDropLocation;

	private TreeMap<Integer, TrackEntry> trackVerticalOffset;

	private static final int GROUP_INDENT = 16;
	private final java.util.Map<TrackEntry, Integer> trackDepths = new java.util.IdentityHashMap<>();

	private void collectTrackDepths(List<TrackEntry> entries, int depth) {
		for (TrackEntry entry : entries) {
			trackDepths.put(entry, depth);
			if (entry.hierState == HierState.OPENED) collectTrackDepths(entry.waveforms, depth + 1);
		}
	}

	private int nameIndent(TrackEntry entry) {
		return trackDepths.getOrDefault(entry, 0) * GROUP_INDENT;
	}

	private IWaveformStyleProvider styleProvider;

	protected TrackEntry lastClickedEntry;

	class ValueMouseListener implements MouseListener {
		Canvas canvas;
		ValueMouseListener(Canvas c) {
			canvas = c;
		}
		@Override
		public void mouseDown(MouseEvent e) {
			if (e.button == 1) {
				canvas.setFocus();
				Entry<Integer, TrackEntry> entry = trackVerticalOffset.floorEntry(e.y);
				if (entry != null)
					entry.getValue().selected = true;
			} else if (e.button == 3) {
				ISelection sel = getSelection();
				if(sel instanceof StructuredSelection) {
					if(((StructuredSelection)sel).isEmpty()) {
						Entry<Integer, TrackEntry> entry = trackVerticalOffset.floorEntry(e.y);
						if(entry!=null) {
							setSelection(new StructuredSelection(entry.getValue()), false, false);
							lastClickedEntry = entry.getValue();
						} else {
							setSelection(null);
							lastClickedEntry = null;
						}
					} else {
						@SuppressWarnings("unchecked")
						long c = ((IStructuredSelection)sel).toList().stream().filter(x -> x instanceof TrackEntry).count();
						if(c==1) {
							Entry<Integer, TrackEntry> entry = trackVerticalOffset.floorEntry(e.y);
							@SuppressWarnings("unchecked")
							Optional<TrackEntry> o = ((IStructuredSelection)sel).toList().stream().filter(x -> x instanceof TrackEntry).findFirst();
							if(!entry.getValue().equals(o.get())) {
								setSelection(new StructuredSelection(entry.getValue()), false, false);
								lastClickedEntry = entry.getValue();
							}
						}
					}
				}
				Menu topMenu = canvas.getMenu();
				if (topMenu != null)
					topMenu.setVisible(true);
			}
		}

		@Override
		public void mouseUp(MouseEvent e) {
			if (e.button == 1) {
				Entry<Integer, TrackEntry> entry = trackVerticalOffset.floorEntry(e.y);
				if (entry != null) {
					if (e.widget == nameList && e.x >= nameIndent(entry.getValue()) && e.x < nameIndent(entry.getValue()) + 16 && entry.getValue().isExpandable()) {
						setGroupExpanded(entry.getValue(), entry.getValue().hierState != HierState.OPENED);
						lastClickedEntry = entry.getValue();
						return;
					}
					if ((e.stateMask & SWT.SHIFT) != 0) {
						if (lastClickedEntry != null && lastClickedEntry.selected) {
							List<TrackEntry> visible = TrackEntry.visibleTracks(streams);
						int firstIdx = visible.indexOf(lastClickedEntry);
							int lastIdx = visible.indexOf(entry.getValue());
							List<TrackEntry> res = firstIdx > lastIdx ? visible.subList(lastIdx, firstIdx + 1)
									: visible.subList(firstIdx, lastIdx + 1);
							setSelection(new StructuredSelection(res), (e.stateMask & SWT.CTRL) != 0, false);
						} else
							setSelection(new StructuredSelection(entry.getValue()), (e.stateMask & SWT.CTRL) != 0, false);
					} else {
						setSelection(new StructuredSelection(entry.getValue()), (e.stateMask & SWT.CTRL) != 0, false);
					}
					lastClickedEntry = entry.getValue();
				}
			}
		}
		
		@Override
		public void mouseDoubleClick(MouseEvent e) {
			Entry<Integer, TrackEntry> entry = trackVerticalOffset.floorEntry(e.y);
			if (entry == null || e.y >= entry.getKey() + entry.getValue().height) return;
			TrackEntry track = entry.getValue();
			setSelection(new StructuredSelection(track), false, false);
			lastClickedEntry = track;
			if (track.isExpandable()) {
				setGroupExpanded(track, track.hierState != HierState.OPENED);
				return;
			}
			for (IWaveformviewEventListener listener : eventListener)
				listener.onTrackEntryDoubleClickEvent(track);
		}

	}
	
	class WaveformMouseListener implements PaintListener, Listener {
		Point start;
		Point end;
		List<Object> initialSelected;
		boolean down = false;

		@Override
		public void paintControl(PaintEvent e) {
			if (down) {
				GC gc = e.gc;
				gc.setAlpha(128);
				int minX = Math.min(start.x, end.x);
				int width = Math.max(start.x, end.x) - minX;
				int yTop = waveformCanvas.getRulerHeight();
				int yBottom = waveformCanvas.getSize().y;
				gc.fillRectangle(minX, yTop, width, yBottom);
			}
		}

		private void mouseUp(MouseEvent e) {
			down = false;
			if (start == null)
				return;
			if ((e.stateMask & SWT.MODIFIER_MASK & ~(SWT.SHIFT | SWT.CTRL)) != 0)
				return; // don't react on modifier except shift and control
			boolean isCtrl = (e.stateMask & SWT.CTRL)!=0;
			boolean isShift = (e.stateMask & SWT.SHIFT)!=0;
			if (e.button == 1) {
				if (Math.abs(e.x - start.x) > 3) { // was drag event
					asyncUpdate(e.widget);
					long startTime = waveformCanvas.getTimeForOffset(start.x);
					long endTime = waveformCanvas.getTimeForOffset(end.x);
					if(startTime<endTime) {
						waveformCanvas.setVisibleRange(startTime, endTime);
					} else if(start.x!=end.x){
						long targetTimeRange = startTime-endTime;
						long currentTimeRange = waveformCanvas.getMaxVisibleTime() - waveformCanvas.getMinVisibleTime();
						long factor = currentTimeRange/targetTimeRange *waveformCanvas.getScale();
						waveformCanvas.setScalingFactor(factor, (startTime+endTime)/2);
												
					}
				} else if( isShift) { // set marker (button 1 and shift)
					setMarkerTime(selectedMarker, snapOffsetToEvent(start));
				} else if(isCtrl) {	// set cursor (button 1 and ctrl)
					setCursorTime(snapOffsetToEvent(start));
				} else { // set cursor (button 1 only)
					if (Math.abs(e.y - start.y) < 3) {
						// first set cursor time
						setCursorTime(snapOffsetToEvent(start));
						// then set selection and reveal
						setSelection(new StructuredSelection(initialSelected));
					}
				}
			} else if (e.button == 2) { // set marker (button 2)
				setMarkerTime(selectedMarker, snapOffsetToEvent(start));
			}
			asyncUpdate(e.widget);
		}

		protected long snapOffsetToEvent(Point p) {
			long time = waveformCanvas.getTimeForOffset(p.x);
			long scaling = 5 * waveformCanvas.getScale();
			for (Object o : waveformCanvas.getElementsAt(p)) {
				EventEntry floorEntry = null;
				EventEntry ceilEntry = null;
				if (o instanceof TrackEntry) {
					TrackEntry entry = (TrackEntry) o;
					IEventList map = waveformCanvas.events(entry.waveform);
					floorEntry = map.floorEntry(time);
					ceilEntry = map.ceilingEntry(time);
				} else if (o instanceof ITx) {
					IEventList map = waveformCanvas.events(((ITx) o).getStream());
					floorEntry = map.floorEntry(time);
					ceilEntry = map.ceilingEntry(time);
				}
				if (floorEntry != null && time - floorEntry.timestamp > scaling)
					floorEntry = null;
				if (ceilEntry != null && ceilEntry.timestamp - time > scaling)
					ceilEntry = null;
				if (ceilEntry == null && floorEntry != null) {
					time = floorEntry.timestamp;
				} else if (ceilEntry != null && floorEntry == null) {
					time = ceilEntry.timestamp;
				} else if (ceilEntry != null && floorEntry != null) {
					time = time - floorEntry.timestamp < ceilEntry.timestamp - time ? floorEntry.timestamp
							: ceilEntry.timestamp;
				}
			}
			return time;
		}

		@Override
		public void handleEvent(Event e) {
			switch (e.type) {
			case SWT.MouseWheel:
			case SWT.MouseHorizontalWheel:
				if (e.count == 0) break;
				if((e.stateMask & SWT.CTRL) != 0) {
					if(e.count<0) // up scroll
						waveformCanvas.setScale(waveformCanvas.getScale()*11/10);
					else // down scroll
						waveformCanvas.setScale(waveformCanvas.getScale()*10/11);
					e.doit=false;
				} else if(e.type == SWT.MouseHorizontalWheel || (e.stateMask & SWT.SHIFT) != 0) {
					long lower = waveformCanvas.getMinVisibleTime();
					long step = Math.max(1, waveformCanvas.getClientArea().width/10) * waveformCanvas.getScale();
					if(e.count<0) { // up scroll
						long remaining = Math.max(0, waveformCanvas.getMaxTime()-lower);
						long newLower = lower+Math.min(step, remaining);
						waveformCanvas.setMinVisibleTime(newLower);
					} else {// down scroll
						long newLower = Math.max(0, lower-step);
						waveformCanvas.setMinVisibleTime(newLower);
					}
					e.doit=false;
				}
				break;
			case SWT.MouseDown:
				start = new Point(e.x, e.y);
				end = new Point(e.x, e.y);
				if ((e.stateMask & SWT.MODIFIER_MASK) != 0)
					return; // don't react on modifier
				if (e.button == 1) {
					waveformCanvas.setFocus();
					down = true;
					initialSelected = waveformCanvas.getElementsAt(start);
				} else if (e.button == 3 && e.y >= waveformCanvas.getRulerHeight()) {
					Menu topMenu = top.getMenu();
					if (topMenu != null)
						topMenu.setVisible(true);
				}
				break;
			case SWT.MouseUp:
				mouseUp(new MouseEvent(e));
				break;
			case SWT.MouseMove:
				if (down) {
					end = new Point(e.x, e.y);
					asyncUpdate(e.widget);
				}
				break;
			default:
				break;
			}
		}
	}

	protected WaveformMouseListener waveformMouseListener = new WaveformMouseListener();

	public WaveformView(Composite parent, IWaveformStyleProvider styleProvider) {
		this.styleProvider = styleProvider;

		pcs = new PropertyChangeSupport(this);

		trackVerticalOffset = new TreeMap<>();
		tracksVerticalHeight = 0;

		streams = new ObservableList<>();
		streams.addPropertyChangeListener("content", this);

		top = parent;
		top.setLayout(new FillLayout(SWT.HORIZONTAL));

		SashForm topSash = new SashForm(top, SWT.SMOOTH);
		topSash.setBackground(topSash.getDisplay().getSystemColor(SWT.COLOR_GRAY));

		Composite namePane = new Composite(topSash, SWT.NONE);
		Composite rightPane = new Composite(topSash, SWT.NONE);
		rightPane.setLayout(new FillLayout(SWT.HORIZONTAL));

		SashForm rightSash = new SashForm(rightPane, SWT.SMOOTH);
		rightSash.setBackground(SWTResourceManager.getColor(SWT.COLOR_GRAY));

		Composite valuePane = new Composite(rightSash, SWT.NONE);
		
		Composite waveformPane = new Composite(rightSash, SWT.NONE);
		GridLayout gl_waveformPane = new GridLayout(1, false);
		gl_waveformPane.verticalSpacing = 0;
		gl_waveformPane.marginWidth = 0;
		gl_waveformPane.marginHeight = 0;
		waveformPane.setLayout(gl_waveformPane);
		
		waveformCanvas = new WaveformCanvas(waveformPane, SWT.NONE | SWT.V_SCROLL /*| SWT.H_SCROLL*/, styleProvider, new ZoomBar.IProvider() {
			
			@Override
			public ZoomBar getScrollBar() {
				ZoomBar timeSliderPane = new ZoomBar(waveformPane, SWT.NONE);
				GridData gd_timeSliderPane = new GridData(SWT.FILL, SWT.BOTTOM, false, false, 1, 1);
				timeSliderPane.setLayoutData(gd_timeSliderPane);
				return timeSliderPane;
			}
		});
		waveformCanvas.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true, 1, 1));
		
		// create the name pane
		createTextPane(namePane, "Name");

		namePaneHeader = namePane.getChildren()[0];
		namePane.setBackground(SWTResourceManager.getColor(SWT.COLOR_WIDGET_BACKGROUND));

		nameListScrolled = new ScrolledComposite(namePane, SWT.H_SCROLL | SWT.V_SCROLL);
		nameListScrolled.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true, 1, 1));
		nameListScrolled.setExpandHorizontal(true);
		nameListScrolled.setExpandVertical(true);
		nameListScrolled.setAlwaysShowScrollBars(true);
		nameListScrolled.addControlListener(new ControlAdapter() {
			@Override
			public void controlResized(ControlEvent e) {
				nameListScrolled.getVerticalBar().setVisible(false);
				if(nameListScrolled.getSize().y == nameList.getSize().y) {
					((GridData)nameFill.getLayoutData()).heightHint=18;
					namePane.layout();
				}
			}
		});
		nameList = new Canvas(nameListScrolled, SWT.NONE) {
			@Override
			public Point computeSize(int wHint, int hHint, boolean changed) {
				Rectangle bounds = super.getClientArea();
				return new Point(bounds.width, bounds.height);
			}
		};
		nameList.addListener(SWT.Paint, (Event event) -> {
			if (!trackVerticalOffset.isEmpty()) {
				GC gc = event.gc;
				Rectangle rect = ((Canvas) event.widget).getClientArea();
				paintNames(gc, rect);
			}
			paintStreamDropIndicator(event.gc);
		});

		nameList.addMouseListener(new ValueMouseListener(nameList));
		nameList.addListener(SWT.MouseDown, event -> {
	        if (event.button == 1) nameList.setFocus();
	    });
		nameListScrolled.setContent(nameList);
		nameFill = createFill(namePane);
		createTextPane(valuePane, "Value");

		valuePane.setBackground(SWTResourceManager.getColor(SWT.COLOR_WIDGET_BACKGROUND));
		valueListScrolled = new ScrolledComposite(valuePane, SWT.H_SCROLL | SWT.V_SCROLL);
		valueListScrolled.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true, 1, 1));
		valueListScrolled.setExpandHorizontal(true);
		valueListScrolled.setExpandVertical(true);
		valueListScrolled.setAlwaysShowScrollBars(true);
		valueListScrolled.addControlListener(new ControlAdapter() {
			@Override
			public void controlResized(ControlEvent e) {
				valueListScrolled.getVerticalBar().setVisible(false);
				if(valueListScrolled.getSize().y == valueList.getSize().y) {
					((GridData)valueFill.getLayoutData()).heightHint=18;
					valuePane.layout();
				}
			}
		});
		valueList = new Canvas(valueListScrolled, SWT.NONE) {
			@Override
			public Point computeSize(int wHint, int hHint, boolean changed) {
				Rectangle bounds = super.getClientArea();
				return new Point(bounds.width, bounds.height);
			}
		};
		valueList.addListener(SWT.Paint, (Event event) -> {
			if (!trackVerticalOffset.isEmpty()) {
				GC gc = event.gc;
				Rectangle rect = ((Canvas) event.widget).getClientArea();
				paintValues(gc, rect);
			}
		});
		valueList.addMouseListener(new ValueMouseListener(valueList));
		valueList.addListener(SWT.MouseDown, event -> {
	        if (event.button == 1) valueList.setFocus();
	    });

		valueListScrolled.setContent(valueList);
		valueFill = createFill(valuePane);

		waveformCanvas.setMaxTime(1);
        waveformCanvas.dataChanged = this::update;
		waveformCanvas.addPaintListener(waveformMouseListener);
		waveformCanvas.addListener(SWT.MouseDown, waveformMouseListener);
		waveformCanvas.addListener(SWT.MouseUp, waveformMouseListener);
		waveformCanvas.addListener(SWT.MouseMove, waveformMouseListener);
		waveformCanvas.addListener(SWT.MouseWheel, waveformMouseListener);
		waveformCanvas.addListener(SWT.MouseHorizontalWheel, waveformMouseListener);

		nameListScrolled.getVerticalBar().addListener(SWT.Selection,
				e -> synchronizeVerticalScroll(nameListScrolled.getOrigin().y));
		valueListScrolled.getVerticalBar().addListener(SWT.Selection,
				e -> synchronizeVerticalScroll(valueListScrolled.getOrigin().y));
		waveformCanvas.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				synchronizeVerticalScroll(-waveformCanvas.getOrigin().y);
			}
		});
		// ScrolledComposite can adjust its origin during layout without a Selection event.
		nameList.addListener(SWT.Move, e -> synchronizeVerticalScroll(nameListScrolled.getOrigin().y));
		valueList.addListener(SWT.Move, e -> synchronizeVerticalScroll(valueListScrolled.getOrigin().y));
		nameListScrolled.addListener(SWT.Resize, e -> queueVerticalLayout());
		valueListScrolled.addListener(SWT.Resize, e -> queueVerticalLayout());
		waveformCanvas.addListener(SWT.Resize, e -> queueVerticalLayout());

		topSash.setWeights(new int[] { 25, 75 });
		rightSash.setWeights(new int[] { 10, 90 });

		createStreamDragSource(nameList);
		createStreamDragSource(valueList);
		createStreamDropTarget(nameList);
		createStreamDropTarget(valueList);
		createWaveformDragSource(waveformCanvas);
		createWaveformDropTarget(waveformCanvas);

		toolTipHandler = new ToolTipHandler(parent.getShell());
		toolTipHandler.activateHoverHelp(waveformCanvas);
		nameList.addMouseMoveListener(event -> {
			Entry<Integer, TrackEntry> row = trackVerticalOffset.floorEntry(event.y);
			TrackEntry track = row != null && event.y < row.getKey() + row.getValue().height ? row.getValue() : null;
			nameList.setToolTipText(track != null && track.getAlias() != null ? track.waveform.getFullName() : null);
		});
		nameList.addListener(SWT.MouseExit, event -> nameList.setToolTipText(null));
		// Handle modified and horizontal wheel events before native scrolling, once.
		Listener wheelFilter = event -> {
			if (event.widget == waveformCanvas && (event.type == SWT.MouseHorizontalWheel
					|| (event.stateMask & (SWT.CTRL | SWT.SHIFT)) != 0)) {
				waveformMouseListener.handleEvent(event);
				event.doit = false;
				event.type = SWT.None;
			}
		};
		var display = waveformCanvas.getDisplay();
		display.addFilter(SWT.MouseWheel, wheelFilter);
		display.addFilter(SWT.MouseHorizontalWheel, wheelFilter);
		waveformCanvas.addDisposeListener(event -> {
			if (!display.isDisposed()) {
				display.removeFilter(SWT.MouseWheel, wheelFilter);
				display.removeFilter(SWT.MouseHorizontalWheel, wheelFilter);
			}
		});
		getControl().addListener(SWT.Resize, e -> queueVerticalLayout());
	}

	private Control createFill(Composite pane) {
		Label cLabel = new Label(pane, SWT.NONE);
		cLabel.setBackground(SWTResourceManager.getColor(SWT.COLOR_WIDGET_BACKGROUND));
		GridData gd_cLabel = new GridData(SWT.FILL, SWT.FILL, true, false, 1, 1);
		gd_cLabel.heightHint = 0;
		cLabel.setLayoutData(gd_cLabel);
		return cLabel;
	}

	private void createTextPane(Composite namePane, String text) {
		GridLayout glNamePane = new GridLayout(1, false);
		glNamePane.verticalSpacing = 0;
		glNamePane.marginWidth = 0;
		glNamePane.horizontalSpacing = 0;
		glNamePane.marginHeight = 0;
		namePane.setLayout(glNamePane);

		CLabel nameLabel = new CLabel(namePane, SWT.NONE);
		GridData gdNameLabel = new GridData(SWT.CENTER, SWT.CENTER, true, false, 1, 1);
		gdNameLabel.heightHint = waveformCanvas.getRulerHeight() - 2;
		nameLabel.setLayoutData(gdNameLabel);
		nameLabel.setText(text);

		Label nameSep = new Label(namePane, SWT.SEPARATOR | SWT.HORIZONTAL);
		nameSep.setBackground(SWTResourceManager.getColor(SWT.COLOR_DARK_GRAY));
		nameSep.setForeground(SWTResourceManager.getColor(SWT.COLOR_BLACK));
		GridData gdNameSep = new GridData(SWT.FILL, SWT.CENTER, true, false, 1, 1);
		gdNameSep.heightHint = 2;
		nameSep.setLayoutData(gdNameSep);
	}

	@Override
	public void propertyChange(PropertyChangeEvent pce) {
		if (!"size".equals(pce.getPropertyName()) && !"content".equals(pce.getPropertyName())) return;
		revealAfterUpdate |= revealSelected;
		revealSelected = false;
		if (updateQueued) return;
		updateQueued = true;
		waveformCanvas.getDisplay().asyncExec(() -> {
			if (!updateQueued || waveformCanvas.isDisposed()) return;
			update();
		});
	}

	@Override
	public TrackEntry groupSelectedTracks(String name) {
		TrackEntry group = TrackEntry.groupTracks(streams, currentWaveformSelection, name, styleProvider);
		if (group == null) return null;
		update();
		setSelection(new StructuredSelection(group));
		return group;
	}

	@Override
	public void ungroupTracks(TrackEntry group) {
		if (!TrackEntry.ungroupTracks(streams, group)) return;
		update();
		setSelection(new StructuredSelection(group.waveforms));
	}

	@Override
	public void setGroupExpanded(TrackEntry group, boolean expanded) {
		if (!group.isExpandable()) return;
		group.setExpanded(expanded);
		update();
		setSelection(new StructuredSelection(group));
	}

	public void update() {
		if (waveformCanvas.isDisposed()) return;
		updateQueued = false;
        waveformCanvas.retainData(streams);
		setStreamDropLocation(null);
		int scrollY = -waveformCanvas.getOrigin().y;
		layoutInProgress = true;
		TextLayout tl = new TextLayout(waveformCanvas.getDisplay());
		try {
			tracksVerticalHeight = 0;
			int nameMaxWidth = 0;
			trackVerticalOffset.clear();
			trackDepths.clear();
			collectTrackDepths(streams, 0);
			waveformCanvas.clearAllWaveformPainter(false);
			boolean even = true;
			tl.setFont(styleProvider.getNameFont());
			for (TrackEntry entry : TrackEntry.visibleTracks(streams)) {
				addPainter(even, entry);
				trackVerticalOffset.put(tracksVerticalHeight, entry);
				tl.setText(entry.getDisplayName());
				nameMaxWidth = Math.max(nameMaxWidth, tl.getBounds().width + nameIndent(entry)
						+ (entry.hierState == HierState.NONE && nameIndent(entry) == 0 ? 5 : 18));
				tracksVerticalHeight += entry.height;
				even = !even;
			}
			nameContentWidth = nameMaxWidth + 15;
			updateValueList();
			top.layout(true, true);
			alignVerticalRanges();
		} finally {
			tl.dispose();
			layoutInProgress = false;
		}
		if (trackVerticalOffset.isEmpty()) waveformCanvas.setOrigin(0, 0);
		synchronizeVerticalScroll(scrollY);
		if (revealAfterUpdate) {
			revealAfterUpdate = false;
			currentWaveformSelection.forEach(entry -> waveformCanvas.reveal(entry.waveform));
		}
		nameList.redraw();
		valueList.redraw();
		waveformCanvas.redraw();
	}

	/** All panes use the same track viewport; extra space is blank bottom padding. */
	private void alignVerticalRanges() {
		int nameHeight = Math.max(0, nameListScrolled.getClientArea().height);
		int valueHeight = Math.max(0, valueListScrolled.getClientArea().height);
		int waveformHeight = Math.max(0, waveformCanvas.getClientArea().height - waveformCanvas.getRulerHeight());
		int viewport = Math.min(waveformHeight, Math.min(nameHeight, valueHeight));
		int maximumScroll = Math.max(0, tracksVerticalHeight - viewport);
		nameList.setSize(nameContentWidth, Math.max(tracksVerticalHeight, nameHeight + maximumScroll));
		nameListScrolled.setMinSize(nameContentWidth, Math.max(tracksVerticalHeight, nameHeight + maximumScroll));
		valueList.setSize(valueContentWidth, Math.max(tracksVerticalHeight, valueHeight + maximumScroll));
		valueListScrolled.setMinSize(valueContentWidth, Math.max(tracksVerticalHeight, valueHeight + maximumScroll));
		nameListScrolled.layout();
		valueListScrolled.layout();
		waveformCanvas.setVerticalScrollPadding(waveformHeight - viewport);
	}

	private void synchronizeVerticalScroll(int requestedY) {
		if (layoutInProgress || synchronizingScroll || waveformCanvas.isDisposed()) return;
		synchronizingScroll = true;
		try {
			waveformCanvas.setOrigin(waveformCanvas.getOrigin().x, -Math.max(0, requestedY));
			int y = -waveformCanvas.getOrigin().y;
			nameListScrolled.setOrigin(nameListScrolled.getOrigin().x, y);
			valueListScrolled.setOrigin(valueListScrolled.getOrigin().x, y);
			// During a native resize a follower may still have its old range.
			int accepted = Math.min(y, Math.min(nameListScrolled.getOrigin().y, valueListScrolled.getOrigin().y));
			if (accepted != y) {
				waveformCanvas.setOrigin(waveformCanvas.getOrigin().x, -accepted);
				nameListScrolled.setOrigin(nameListScrolled.getOrigin().x, accepted);
				valueListScrolled.setOrigin(valueListScrolled.getOrigin().x, accepted);
			}
		} finally {
			synchronizingScroll = false;
		}
	}

	private void queueVerticalLayout() {
		if (layoutInProgress || verticalLayoutQueued || waveformCanvas.isDisposed()) return;
		verticalLayoutQueued = true;
		waveformCanvas.getDisplay().asyncExec(() -> {
			verticalLayoutQueued = false;
			if (waveformCanvas.isDisposed()) return;
			int y = -waveformCanvas.getOrigin().y;
			layoutInProgress = true;
			try { alignVerticalRanges(); }
			finally { layoutInProgress = false; }
			synchronizeVerticalScroll(y);
		});
	}

	private void addPainter(boolean even, TrackEntry streamEntry) {
		streamEntry.height = styleProvider.getTrackHeight();
		streamEntry.vOffset = tracksVerticalHeight;
		if (streamEntry.waveform.getType().isTransaction()) {
			streamEntry.currentValue = "";
			streamEntry.height *= waveformCanvas.rows(streamEntry.waveform);
			IWaveformPainter painter = new StreamPainter(waveformCanvas, even, streamEntry);
			waveformCanvas.addWaveformPainter(painter, false);
		} else if (streamEntry.waveform.getType() == WaveformType.SIGNAL) {
			streamEntry.currentValue = "---";
			waveformCanvas.addWaveformPainter(new SignalPainter(waveformCanvas, even, streamEntry), false);
		} else if (streamEntry.waveform.getType() == WaveformType.EMPTY) {
			streamEntry.currentValue = "";
			waveformCanvas.addWaveformPainter(new EmptyPainter(waveformCanvas, even, streamEntry), false);
		}
	}

	private int calculateValueWidth() {
		TextLayout tl = new TextLayout(waveformCanvas.getDisplay());
		tl.setFont(styleProvider.getNameFontHighlite());
		int valueMaxWidth = 0;
		for (TrackEntry v : TrackEntry.visibleTracks(streams)) {
			tl.setText(v.currentValue);
			valueMaxWidth = Math.max(valueMaxWidth, tl.getBounds().width);
		}
		tl.dispose();
		return valueMaxWidth + 15;
	}

	private void updateValueList() {
		final Long time = getCursorTime();
		TrackEntry.visibleTracks(streams).stream().forEach(entry -> {
			if (entry.waveform.getType() == WaveformType.SIGNAL) {
				IEvent[] value = waveformCanvas.value(entry.waveform, time);
                entry.currentValue = com.minres.scviewer.database.ui.SignalValueFormatter.format(value, entry.valueDisplay);
			} else if (entry.waveform.getType().isTransaction()) {
				ITx[] resultsList = new ITx[waveformCanvas.rows(entry.waveform)];
				EventEntry firstTx = waveformCanvas.events(entry.waveform).floorEntry(time);
				if (firstTx != null) {
					do {
						for (IEvent e : firstTx.events) {
							if (e instanceof ITxEvent) {
								ITxEvent evt = ((ITxEvent) e);
								ITx tx = evt.getTransaction();
								if ((evt.getKind() == EventKind.BEGIN || evt.getKind() == EventKind.SINGLE)
										&& tx.getBeginTime() <= time && tx.getEndTime() >= time
										&& resultsList[evt.getRowIndex()] == null)
									resultsList[evt.getRowIndex()] = evt.getTransaction();
							}
						}
						firstTx = waveformCanvas.events(entry.waveform).lowerEntry(firstTx.timestamp);
					} while (firstTx != null && !isArrayFull(resultsList));
					boolean separator = false;
					StringBuilder sb = new StringBuilder();
					for (ITx o : resultsList) {
						if (separator)
							sb.append("|");
						if (o != null)
							sb.append(o.getGenerator().getName());
						separator = true;
					}
					entry.currentValue = sb.toString();
				}
			}
		});
		int width = calculateValueWidth();
		if (valueContentWidth != width) {
			valueContentWidth = width;
			valueListScrolled.setMinWidth(width);
			if (!layoutInProgress) queueVerticalLayout();
		}
		valueList.redraw();
	}

	private boolean isArrayFull(Object[] array) {
		for (Object o : array) {
			if (o == null)
				return false;
		}
		return true;
	}

	/*
	 * (non-Javadoc)
	 * 
	 * @see
	 * com.minres.scviewer.database.swt.IWaveformPanel#addSelectionChangedListener(
	 * org.eclipse.jface.viewers.ISelectionChangedListener)
	 */
	@Override
	public void addSelectionChangedListener(ISelectionChangedListener listener) {
		selectionChangedListeners.add(listener);
	}

	/*
	 * (non-Javadoc)
	 * 
	 * @see com.minres.scviewer.database.swt.IWaveformPanel#
	 * removeSelectionChangedListener(org.eclipse.jface.viewers.
	 * ISelectionChangedListener)
	 */
	@Override
	public void removeSelectionChangedListener(ISelectionChangedListener listener) {
		selectionChangedListeners.remove(listener);
	}

	/*
	 * (non-Javadoc)
	 * 
	 * @see com.minres.scviewer.database.swt.IWaveformPanel#getControl()
	 */
	@Override
	public Control getControl() {
		return top;
	}

	/*
	 * (non-Javadoc)
	 * 
	 * @see com.minres.scviewer.database.swt.IWaveformPanel#getNameControl()
	 */
	@Override
	public Control getNameControl() {
		return nameList;
	}

	/*
	 * (non-Javadoc)
	 * 
	 * @see com.minres.scviewer.database.swt.IWaveformPanel#getValueControl()
	 */
	@Override
	public Control getValueControl() {
		return valueList;
	}

	/*
	 * (non-Javadoc)
	 * 
	 * @see com.minres.scviewer.database.swt.IWaveformPanel#getWaveformControl()
	 */
	@Override
	public Control getWaveformControl() {
		return waveformCanvas;
	}

	/*
	 * (non-Javadoc)
	 * 
	 * @see com.minres.scviewer.database.swt.IWaveformPanel#getSelection()
	 */
	@Override
	public ISelection getSelection() {
		return new WaveformSelection(currentTxSelection, currentWaveformSelection).toSelection();
	}

	/*
	 * (non-Javadoc)
	 * 
	 * @see
	 * com.minres.scviewer.database.swt.IWaveformPanel#setSelection(org.eclipse.
	 * jface.viewers.ISelection)
	 */
	@Override
	public void setSelection(ISelection selection) {
		setSelection(selection, false, false);
	}

	/*
	 * (non-Javadoc)
	 * 
	 * @see
	 * com.minres.scviewer.database.swt.IWaveformPanel#setSelection(org.eclipse.
	 * jface.viewers.ISelection, boolean)
	 */
	@Override
	public void setSelection(ISelection selection, boolean showIfNeeded) {
		setSelection(selection, false, showIfNeeded);
	}

	/*
	 * (non-Javadoc)
	 * 
	 * @see
	 * com.minres.scviewer.database.swt.IWaveformPanel#addToSelection(org.eclipse.
	 * jface.viewers.ISelection, boolean)
	 */
	@Override
	public void addToSelection(ISelection selection, boolean showIfNeeded) {
		setSelection(selection, true, showIfNeeded);
	}

	public void setSelection(ISelection selection, boolean add, boolean addIfNeeded) {
		WaveformSelection requested = WaveformSelection.from(selection);
		currentWaveformSelection.forEach(e -> e.selected = false);
		if (!add || (requested.transaction() == null && requested.tracks().isEmpty())) {
			currentWaveformSelection.clear();
			currentTxSelection = null;
		}
		if (requested.transaction() != null) {
			ITx transaction = requested.transaction();
			TrackEntry track = requested.track();
			if (track == null) track = getEntryFor(transaction);
			if (track == null && addIfNeeded) {
				track = getEntryFor(transaction.getStream());
				if (track == null) {
					track = new TrackEntry(transaction.getStream(), styleProvider);
					streams.add(track);
				}
			}
			currentWaveformSelection.clear();
			if (track != null) currentWaveformSelection.add(track);
			currentTxSelection = track == null ? null : transaction;
		} else {
			for (TrackEntry track : requested.tracks())
				if (!currentWaveformSelection.contains(track)) currentWaveformSelection.add(track);
		}
		currentWaveformSelection.forEach(e -> {
			e.selected = true;
			waveformCanvas.reveal(e.waveform);
		});
		waveformCanvas.setSelected(getSelection());
		valueList.redraw();
		nameList.redraw();
		fireSelectionChanged();
	}

	protected void fireSelectionChanged() {
		if (currentWaveformSelection == null)
			return;
		ISelection selection = getSelection();
		Object[] list = selectionChangedListeners.getListeners();
		for (int i = 0; i < list.length; i++) {
			((ISelectionChangedListener) list[i]).selectionChanged(new SelectionChangedEvent(this, selection));
		}
	}

	/*
	 * (non-Javadoc)
	 * 
	 * @see
	 * com.minres.scviewer.database.swt.IWaveformPanel#moveSelection(com.minres.
	 * scviewer.database.swt.GotoDirection)
	 */
	@Override
	public void moveSelection(GotoDirection direction) {
		if (direction == GotoDirection.NEXT || direction == GotoDirection.PREV)
			moveSelection(direction, NEXT_PREV_IN_STREAM);
		else {
			if (currentWaveformSelection.size() == 1) {
				List<TrackEntry> visible = TrackEntry.visibleTracks(streams);
				int idx = visible.indexOf(currentWaveformSelection.get(0));
				if (direction == GotoDirection.UP && idx > 0) {
					setSelection(new StructuredSelection(visible.get(idx - 1)));
				} else if (direction == GotoDirection.DOWN && idx < (visible.size() - 1)) {
					setSelection(new StructuredSelection(visible.get(idx + 1)));
				}
			}
		}
	}

	/*
	 * (non-Javadoc)
	 * 
	 * @see
	 * com.minres.scviewer.database.swt.IWaveformPanel#moveSelection(com.minres.
	 * scviewer.database.swt.GotoDirection,
	 * com.minres.scviewer.database.RelationType)
	 */
	@Override
	public void moveSelection(GotoDirection direction, RelationType relationType) {
		if (currentWaveformSelection.size() != 1 && currentTxSelection == null)
			return;
		TrackEntry selectedWaveform = currentWaveformSelection.size() == 1 ? currentWaveformSelection.get(0)
				: getEntryFor(currentTxSelection);
        if (selectedWaveform == null) return;
		if (selectedWaveform.waveform.getType().isTransaction() && currentTxSelection != null) {
			if (relationType.equals(IWaveformView.NEXT_PREV_IN_STREAM)) {
				ITx transaction = null;
				if (direction == GotoDirection.NEXT) {
					IEvent[] eventsList = waveformCanvas.events(selectedWaveform.waveform).get(currentTxSelection.getBeginTime());
                    if (eventsList == null) return;
					boolean meFound = false;
					for (IEvent evt : eventsList) {
						if (evt instanceof ITxEvent && evt.getKind() == EventKind.BEGIN
								|| evt.getKind() == EventKind.SINGLE) {
							if (meFound) {
								transaction = ((ITxEvent) evt).getTransaction();
								break;
							}
							meFound |= ((ITxEvent) evt).getTransaction().equals(currentTxSelection);
						}
					}
					if (transaction == null) {
						EventEntry entry = waveformCanvas.events(selectedWaveform.waveform)
								.higherEntry(currentTxSelection.getBeginTime());
						if (entry != null)
							do {
								for (IEvent evt : entry.events) {
									if (evt instanceof ITxEvent && (evt.getKind() == EventKind.BEGIN
											|| evt.getKind() == EventKind.SINGLE)) {
										transaction = ((ITxEvent) evt).getTransaction();
										break;
									}
								}
								if (transaction == null)
									entry = waveformCanvas.events(selectedWaveform.waveform).higherEntry(entry.timestamp);
							} while (entry != null && transaction == null);
					}
				} else if (direction == GotoDirection.PREV) {
					IEvent[] eventsList = waveformCanvas.events(selectedWaveform.waveform).get(currentTxSelection.getBeginTime());
                    if (eventsList == null) return;
					boolean meFound = false;
					for (IEvent evt : Lists.reverse(Arrays.asList(eventsList))) {
						if (evt instanceof ITxEvent
								&& (evt.getKind() == EventKind.BEGIN || evt.getKind() == EventKind.SINGLE)) {
							if (meFound) {
								transaction = ((ITxEvent) evt).getTransaction();
								break;
							}
							meFound |= ((ITxEvent) evt).getTransaction().equals(currentTxSelection);
						}
					}
					if (transaction == null) {
						EventEntry entry = waveformCanvas.events(selectedWaveform.waveform)
								.lowerEntry(currentTxSelection.getBeginTime());
						if (entry != null)
							do {
								for (IEvent evt : Lists.reverse(Arrays.asList(entry.events))) {
									if (evt instanceof ITxEvent && (evt.getKind() == EventKind.BEGIN
											|| evt.getKind() == EventKind.SINGLE)) {
										transaction = ((ITxEvent) evt).getTransaction();
										break;
									}
								}
								if (transaction == null)
									entry = waveformCanvas.events(selectedWaveform.waveform).lowerEntry(entry.timestamp);
							} while (entry != null && transaction == null);
					}
				}
				if (transaction != null) {
					setSelection(new StructuredSelection(transaction));
				}
			} else {
				ITxRelation tx = null;
				if (direction == GotoDirection.NEXT) {
					Collection<ITxRelation> outRel = waveformCanvas.transactionData.get(currentTxSelection).outgoing();
					tx = selectTxToNavigateTo(outRel, relationType, true);
					if (tx != null)
						setSelection(new StructuredSelection(tx.getTarget()), true);
				} else if (direction == GotoDirection.PREV) {
					Collection<ITxRelation> inRel = waveformCanvas.transactionData.get(currentTxSelection).incoming();
					tx = selectTxToNavigateTo(inRel, relationType, false);
					if (tx != null)
						setSelection(new StructuredSelection(tx.getSource()), true);
				}
			}
		}
	}

	private ITxRelation selectTxToNavigateTo(Collection<ITxRelation> rel, RelationType relationType, boolean target) {
		ArrayList<ITxRelation> candidates = rel.stream().filter(r -> relationType.equals(r.getRelationType()))
				.collect(Collectors.toCollection(ArrayList::new));
		switch (candidates.size()) {
		case 0:
			return null;
		case 1:
			return candidates.get(0);
		default:
			ArrayList<ITxRelation> visibleCandidates = candidates.stream().filter(this::streamsVisible)
			.collect(Collectors.toCollection(ArrayList::new));
			if (visibleCandidates.isEmpty()) {
				return new RelSelectionDialog(waveformCanvas.getShell(), candidates, target).open();
			} else if (visibleCandidates.size() == 1) {
				return visibleCandidates.size() == 1 ? visibleCandidates.get(0) : null;
			} else {
				return new RelSelectionDialog(waveformCanvas.getShell(), visibleCandidates, target).open();
			}
		}
	}

	private boolean streamsVisible(ITxRelation relation) {
		final IWaveform src = relation.getSource().getStream();
		final IWaveform tgt = relation.getTarget().getStream();
		return TrackEntry.visibleTracks(streams).stream().anyMatch(x -> x.waveform == src)
				&& TrackEntry.visibleTracks(streams).stream().anyMatch(x -> x.waveform == tgt);
	}

	/*
	 * (non-Javadoc)
	 * 
	 * @see com.minres.scviewer.database.swt.IWaveformPanel#moveCursor(com.minres.
	 * scviewer.database.swt.GotoDirection)
	 */
	@Override
	public void moveCursor(GotoDirection direction) {
		if (currentWaveformSelection.size() != 1)
			return;
		TrackEntry sel = currentWaveformSelection.get(0);
		long time = getCursorTime();
		IEventList map = null;
		if (sel.waveform.getType().isTransaction() || sel.waveform.getType() == WaveformType.SIGNAL) {
			map = waveformCanvas.events(sel.waveform);
		}
		if (map != null) {
			EventEntry entry = direction == GotoDirection.PREV ? map.lowerEntry(time) : map.higherEntry(time);
			if (entry != null) {
				time = entry.timestamp;
				setCursorTime(time);
				waveformCanvas.reveal(time);
				waveformCanvas.redraw();
				updateValueList();
			}
		}

	}

	/*
	 * (non-Javadoc)
	 * 
	 * @see com.minres.scviewer.database.swt.IWaveformPanel#getStreamList()
	 */
	@Override
	public List<TrackEntry> getStreamList() {
		return streams;
	}

	/*
	 * (non-Javadoc)
	 * 
	 * @see com.minres.scviewer.database.swt.IWaveformPanel#deleteSelectedTracks()
	 */
	@Override
	public void deleteSelectedTracks() {
		TrackEntry.removeTracks(streams, WaveformSelection.from(getSelection()).tracks());
		setSelection(new StructuredSelection());
		update();
	}

	/*
	 * (non-Javadoc)
	 * 
	 * @see com.minres.scviewer.database.swt.IWaveformPanel#moveSelected(int)
	 */
	@Override
	public void moveSelectedTrack(int i) {
		if (!currentWaveformSelection.isEmpty()) {
			int idx = streams.indexOf(currentWaveformSelection.get(0));
			for (Object o : currentWaveformSelection)
				streams.remove(o);
			int tgtIdx = idx + i;
			if (tgtIdx < 0)
				tgtIdx = 0;
			if (tgtIdx >= streams.size())
				streams.addAll(currentWaveformSelection);
			else
				streams.addAll(tgtIdx, currentWaveformSelection);
		}
	}

	protected void paintNames(GC gc, Rectangle rect) {
		if (!streams.isEmpty()) {
			try {
				Integer firstKey = trackVerticalOffset.floorKey(rect.y);
				if (firstKey == null)
					firstKey = trackVerticalOffset.firstKey();
				Integer lastKey = trackVerticalOffset.floorKey(rect.y + rect.height);
				Rectangle subArea = new Rectangle(rect.x, 0, rect.width, styleProvider.getTrackHeight());
				if (lastKey.equals(firstKey)) {
					drawName(gc, subArea, firstKey, trackVerticalOffset.get(firstKey));
				} else {
					for (Entry<Integer, TrackEntry> entry : trackVerticalOffset.subMap(firstKey, true, lastKey, true)
							.entrySet()) {
						drawName(gc, subArea, entry.getKey(), entry.getValue());
					}
				}
			} catch (NoSuchElementException e) {
			}
		}
	}

	protected void paintValues(GC gc, Rectangle rect) {
		if (!streams.isEmpty()) {
			try {
				Integer firstKey = trackVerticalOffset.floorKey(rect.y);
				if (firstKey == null)
					firstKey = trackVerticalOffset.firstKey();
				Integer lastKey = trackVerticalOffset.floorKey(rect.y + rect.height);
				Rectangle subArea = new Rectangle(rect.x, 0, rect.width, styleProvider.getTrackHeight());
				if (lastKey.equals(firstKey)) {
					TrackEntry trackEntry = trackVerticalOffset.get(firstKey);
					IWaveform w = trackEntry.waveform;
					subArea.height = waveformCanvas.rows(w) * styleProvider.getTrackHeight();
					drawValue(gc, subArea, firstKey, trackEntry.currentValue, trackEntry.selected);
				} else {
					for (Entry<Integer, TrackEntry> entry : trackVerticalOffset.subMap(firstKey, true, lastKey, true)
							.entrySet()) {
						IWaveform w = entry.getValue().waveform;
						subArea.height = waveformCanvas.rows(w) * styleProvider.getTrackHeight();
						drawValue(gc, subArea, entry.getKey(), entry.getValue().currentValue,
								entry.getValue().selected);
					}
				}
			} catch (NoSuchElementException e) {
			}
		}
	}

	protected void drawName(GC gc, Rectangle subArea, Integer firstKey, TrackEntry entry) {
		IWaveform w = entry.waveform;
		subArea.height = waveformCanvas.rows(w) * styleProvider.getTrackHeight();
		drawTextFormat(gc, subArea, firstKey, entry.getDisplayName(), entry.selected, entry.hierState, nameIndent(entry));
	}

	protected void drawValue(GC gc, Rectangle subArea, Integer yOffset, String value, boolean highlite) {
		int beginIndex = 0;
		for (int offset = 0; offset < subArea.height; offset += styleProvider.getTrackHeight()) {
			int endIndex = value.indexOf('|', beginIndex);
			String str = endIndex < 0 ? value.substring(beginIndex) : value.substring(beginIndex, endIndex);
			drawTextFormat(gc, new Rectangle(subArea.x, subArea.y, subArea.width, styleProvider.getTrackHeight()),
					yOffset + offset, str, highlite);
			beginIndex = endIndex < 0 ? beginIndex : endIndex + 1;
		}
	}

	protected void drawTextFormat(GC gc, Rectangle subArea, int yOffset, String value, boolean highlite) {
		drawTextFormat(gc, subArea, yOffset, value, highlite, HierState.NONE);
	}
	
	protected void drawTextFormat(GC gc, Rectangle subArea, int yOffset, String value, boolean highlite, HierState state) {
		drawTextFormat(gc, subArea, yOffset, value, highlite, state, 0);
	}

	private void drawTextFormat(GC gc, Rectangle subArea, int yOffset, String value, boolean highlite,
			HierState state, int indent) {
		Point size = gc.textExtent(value);
		int height = styleProvider.getTrackHeight();
		if (highlite) {
			gc.setBackground(styleProvider.getSelectionBackground());
			gc.setForeground(styleProvider.getSelectionForeground());
			gc.fillRectangle(subArea.x, subArea.y + yOffset, subArea.width, subArea.height);
			gc.setFont(styleProvider.getNameFontHighlite());
		} else {
			gc.setBackground(namePaneHeader.getBackground());
			gc.setForeground(namePaneHeader.getForeground());
			gc.setFont(styleProvider.getNameFont());
		}
		gc.drawText(value, subArea.x + indent + (state == HierState.NONE && indent == 0 ? 5 : 18), subArea.y + yOffset + (height - size.y) / 2, true);
		if (state != HierState.NONE) {
			int y = subArea.y + yOffset + height / 2;
			gc.setBackground(gc.getForeground());
			int x = subArea.x + indent;
			gc.fillPolygon(state == HierState.OPENED
					? new int[] {x + 5, y - 3, x + 13, y - 3, x + 9, y + 3}
					: new int[] {x + 6, y - 4, x + 6, y + 4, x + 12, y});
		}

	}

	public void setHighliteRelation(RelationType relationType) {
		this.waveformCanvas.setHighliteRelation(relationType);
	}

	/*
	 * (non-Javadoc)
	 * 
	 * @see com.minres.scviewer.database.swt.IWaveformPanel#setMaxTime(long)
	 */
	@Override
	public void setMaxTime(long maxTime) {
		this.waveformCanvas.setMaxTime(maxTime);
	}

	/*
	 * (non-Javadoc)
	 * 
	 * @see com.minres.scviewer.database.swt.IWaveformPanel#setCursorTime(long)
	 */
	@Override
	public void setCursorTime(long time) {
		final Long oldVal = waveformCanvas.getCursorPainters().get(0).getTime();
		waveformCanvas.getCursorPainters().get(0).setTime(time);
		pcs.firePropertyChange(CURSOR_PROPERTY, oldVal, time);
	}

	/*
	 * (non-Javadoc)
	 * 
	 * @see com.minres.scviewer.database.swt.IWaveformPanel#setMarkerTime(long, int)
	 */
	@Override
	public void setMarkerTime(int marker, long time) {
		if (waveformCanvas.getCursorPainters().size() > marker + 1) {
			final Long oldVal = waveformCanvas.getCursorPainters().get(1 + marker).getTime();
			waveformCanvas.getCursorPainters().get(1 + marker).setTime(time);
			pcs.firePropertyChange(MARKER_PROPERTY, oldVal, time);
		}
	}

	/*
	 * (non-Javadoc)
	 * 
	 * @see com.minres.scviewer.database.swt.IWaveformPanel#getCursorTime()
	 */
	@Override
	public long getCursorTime() {
		return waveformCanvas.getCursorPainters().get(0).getTime();
	}

	/*
	 * (non-Javadoc)
	 * 
	 * @see com.minres.scviewer.database.swt.IWaveformPanel#getActMarkerTime()
	 */
	@Override
	public int getSelectedMarker() {
		return selectedMarker;
	}

	@Override
	public List<ICursor> getCursorList() {
		List<ICursor> cursors = new LinkedList<>();
		for (CursorPainter painter : waveformCanvas.getCursorPainters())
			cursors.add(painter);
		return Collections.unmodifiableList(cursors);
	}

	/*
	 * (non-Javadoc)
	 * 
	 * @see com.minres.scviewer.database.swt.IWaveformPanel#getMarkerTime(int)
	 */
	@Override
	public long getMarkerTime(int index) {
		return waveformCanvas.getCursorPainters().get(index + 1).getTime();
	}

	private void createStreamDragSource(final Canvas canvas) {
		Transfer[] types = new Transfer[] { LocalSelectionTransfer.getTransfer() };
		DragSource dragSource = new DragSource(canvas, DND.DROP_MOVE);
		dragSource.setTransfer(types);
		dragSource.addDragListener(new DragSourceAdapter() {
			@Override
			public void dragStart(DragSourceEvent event) {
				Entry<Integer, TrackEntry> entry = trackVerticalOffset.floorEntry(event.y);
				event.doit = entry != null && event.y < tracksVerticalHeight;
				if (!event.doit) return;
				if (!currentWaveformSelection.contains(entry.getValue()))
					setSelection(new StructuredSelection(entry.getValue()));
				LocalSelectionTransfer.getTransfer()
						.setSelection(new StructuredSelection(currentWaveformSelection));
			}

			@Override
			public void dragFinished(DragSourceEvent event) {
				setStreamDropLocation(null);
			}

			@Override
			public void dragSetData(DragSourceEvent event) {
				if (LocalSelectionTransfer.getTransfer().isSupportedType(event.dataType)) {
					event.data = getSelection();
				}
			}
		});
	}

	/** Resolve the insertion boundary before mutating the list or rebuilding its row offsets. */
	private StreamDropLocation streamDropLocationAt(int y) {
		if (trackVerticalOffset.isEmpty() || y >= tracksVerticalHeight)
			return new StreamDropLocation(streams, null, tracksVerticalHeight);
		Entry<Integer, TrackEntry> entry = trackVerticalOffset.floorEntry(Math.max(0, y));
		if (entry == null) entry = trackVerticalOffset.firstEntry();
		return new StreamDropLocation(TrackEntry.siblingsOf(streams, entry.getValue()), entry.getValue(), entry.getKey());
	}

	private void setStreamDropLocation(StreamDropLocation location) {
		if (java.util.Objects.equals(streamDropLocation, location)) return;
		streamDropLocation = location;
		if (nameList != null && !nameList.isDisposed()) nameList.redraw();
	}

	private void paintStreamDropIndicator(GC gc) {
		if (streamDropLocation == null) return;
		Rectangle area = nameList.getClientArea();
		int y = Math.min(streamDropLocation.y(), area.height - 1);
		var foreground = gc.getForeground();
		int width = gc.getLineWidth();
		gc.setForeground(nameList.getDisplay().getSystemColor(SWT.COLOR_RED));
		gc.setLineWidth(2);
		gc.drawLine(0, y, area.width - 1, y);
		gc.setForeground(foreground);
		gc.setLineWidth(width);
	}

	private List<TrackEntry> draggedTracks() {
		ISelection selection = LocalSelectionTransfer.getTransfer().getSelection();
		if (!(selection instanceof IStructuredSelection structured) || structured.isEmpty()) return List.of();
		List<TrackEntry> tracks = new ArrayList<>();
		for (Object item : structured.toArray()) {
			if (!(item instanceof TrackEntry track)) return List.of();
			tracks.add(track);
		}
		// Moving a group also moves its descendants; don't insert selected children twice.
		return tracks.stream().filter(track -> tracks.stream().noneMatch(parent -> parent != track
				&& TrackEntry.siblingsOf(List.of(parent), track) != null)).toList();
	}

	private boolean canDropTracks(List<TrackEntry> tracks, StreamDropLocation location) {
		return !tracks.isEmpty() && location.siblings() != null && tracks.stream().noneMatch(track ->
				location.before() != null && TrackEntry.siblingsOf(List.of(track), location.before()) != null);
	}

	private boolean isWaveformChild(List<TrackEntry> entries, List<TrackEntry> children, TrackEntry track) {
		for (TrackEntry entry : entries) {
			if (entry.waveforms == children) return track.waveform != null && (
					(entry.isBitVector() && track.waveform.getWidth() == 1 && track.waveform.isBitVector())
					|| (entry.isTransactionStream() && track.waveform.getType() == WaveformType.GENERATOR));
			if (isWaveformChild(entry.waveforms, children, track)) return true;
		}
		return false;
	}

	private void moveTracks(List<TrackEntry> tracks, StreamDropLocation location) {
		List<TrackEntry> inserted = new ArrayList<>();
		boolean copied = false;
		for (TrackEntry track : tracks) {
			List<TrackEntry> siblings = TrackEntry.siblingsOf(streams, track);
			if (siblings != location.siblings() && isWaveformChild(streams, siblings, track)) {
				// Bits and generators remain children of their source waveform.
				// Extract an independent display entry sharing the recorded data.
				TrackEntry copy = new TrackEntry(track.waveform, styleProvider);
				copy.valueDisplay = track.valueDisplay;
				copy.waveDisplay = track.waveDisplay;
				copy.setAlias(track.getAlias());
				inserted.add(copy);
				copied = true;
			} else {
				if (siblings != null) siblings.remove(track);
				inserted.add(track);
			}
		}
		int index = location.before() == null ? location.siblings().size() : location.siblings().indexOf(location.before());
		location.siblings().addAll(index, inserted);
		update();
		if (copied) setSelection(new StructuredSelection(inserted));
	}

	private void createStreamDropTarget(final Canvas canvas) {
		Transfer[] types = new Transfer[] { LocalSelectionTransfer.getTransfer() };
		DropTarget dropTarget = new DropTarget(canvas, DND.DROP_MOVE);
		dropTarget.setTransfer(types);
		dropTarget.addDropListener(new DropTargetAdapter() {
			private void updateFeedback(DropTargetEvent event) {
				StreamDropLocation location = streamDropLocationAt(canvas.toControl(event.x, event.y).y);
				boolean accepted = (event.operations & DND.DROP_MOVE) != 0
						&& event.detail != DND.DROP_COPY && event.detail != DND.DROP_LINK
						&& LocalSelectionTransfer.getTransfer().isSupportedType(event.currentDataType)
						&& canDropTracks(draggedTracks(), location);
				event.detail = accepted ? DND.DROP_MOVE : DND.DROP_NONE;
				event.feedback = DND.FEEDBACK_NONE;
				setStreamDropLocation(accepted ? location : null);
			}

			@Override public void dragEnter(DropTargetEvent event) { updateFeedback(event); }
			@Override public void dragOver(DropTargetEvent event) { updateFeedback(event); }
			@Override public void dragOperationChanged(DropTargetEvent event) { updateFeedback(event); }
			@Override public void dragLeave(DropTargetEvent event) { setStreamDropLocation(null); }
			@Override public void dropAccept(DropTargetEvent event) { updateFeedback(event); }

			@Override
			public void drop(DropTargetEvent event) {
				try {
					StreamDropLocation location = streamDropLocationAt(canvas.toControl(event.x, event.y).y);
					List<TrackEntry> tracks = draggedTracks();
					if (event.detail == DND.DROP_MOVE && LocalSelectionTransfer.getTransfer().isSupportedType(event.currentDataType)
							&& canDropTracks(tracks, location)) moveTracks(tracks, location);
					else event.detail = DND.DROP_NONE;
				} finally { setStreamDropLocation(null); }
			}
		});
	}

	public TrackEntry getEntryFor(ITx source) {
		if(source.getGenerator()==null) return null; 
		Optional<TrackEntry> optGen = TrackEntry.visibleTracks(streams).stream()
				.filter(e -> source.getGenerator().equals(e.waveform))
				.findFirst();
		if (optGen.isPresent())
			return optGen.get();
		if(source.getStream()==null) return null; 
		Optional<TrackEntry> optStr = TrackEntry.visibleTracks(streams).stream().filter(e -> source.getStream().equals(e.waveform)).findFirst();
		if (optStr.isPresent())
			return optStr.get();
		return null;
	}

	@Override
	public TrackEntry getEntryFor(IWaveform source) {
		Optional<TrackEntry> optGen = TrackEntry.visibleTracks(streams).stream().filter(e -> source.equals(e.waveform)).findFirst();
		if (optGen.isPresent())
			return optGen.get();
		return null;
	}

	public List<Object> getElementsAt(Point pt) {
		return waveformCanvas.getElementsAt(pt);
	}

	private void createWaveformDragSource(final Canvas canvas) {
		Transfer[] types = new Transfer[] { LocalSelectionTransfer.getTransfer() };
		DragSource dragSource = new DragSource(canvas, DND.DROP_MOVE);
		dragSource.setTransfer(types);
		dragSource.addDragListener(new DragSourceAdapter() {
			@Override
			public void dragStart(DragSourceEvent event) {
				event.doit = false;
				List<Object> clicked = waveformCanvas.getElementsAt(new Point(event.x, event.y));
				for (Object o : clicked) {
					if (o instanceof CursorPainter) {
						LocalSelectionTransfer.getTransfer().setSelection(new StructuredSelection(o));
						((CursorPainter) o).setDragging(true);
						event.doit = true;
						return;
					}
				}
			}

			@Override
			public void dragSetData(DragSourceEvent event) {
				if (LocalSelectionTransfer.getTransfer().isSupportedType(event.dataType)) {
					event.data = waveformCanvas.getElementsAt(new Point(event.x, event.y));
				}
			}
		});
	}

	private void createWaveformDropTarget(final Canvas canvas) {
		Transfer[] types = new Transfer[] { LocalSelectionTransfer.getTransfer() };
		DropTarget dropTarget = new DropTarget(canvas, DND.DROP_MOVE);
		dropTarget.setTransfer(types);
		dropTarget.addDropListener(new DropTargetAdapter() {
			@Override
			public void drop(DropTargetEvent event) {
				if (LocalSelectionTransfer.getTransfer().isSupportedType(event.currentDataType)) {
					ISelection sel = LocalSelectionTransfer.getTransfer().getSelection();
					if (sel instanceof IStructuredSelection
							&& ((IStructuredSelection) sel).getFirstElement() instanceof CursorPainter) {
						CursorPainter painter = (CursorPainter) ((IStructuredSelection) sel).getFirstElement();
						painter.setDragging(false);
						updateWaveform(canvas, event, painter);
					}
				}
			}

			@Override
			public void dropAccept(DropTargetEvent event) {
				Point offset = canvas.toControl(event.x, event.y);
				if (event.detail != DND.DROP_MOVE
						|| offset.y > trackVerticalOffset.lastKey() + styleProvider.getTrackHeight()) {
					event.detail = DND.DROP_NONE;
				}
			}

			@Override
			public void dragOver(DropTargetEvent event) {
				ISelection sel = LocalSelectionTransfer.getTransfer().getSelection();
				if (sel instanceof IStructuredSelection
						&& ((IStructuredSelection) sel).getFirstElement() instanceof CursorPainter) {
					updateWaveform(canvas, event, (CursorPainter) ((IStructuredSelection) sel).getFirstElement());
				}
			}

			protected void updateWaveform(final Canvas canvas, DropTargetEvent event, CursorPainter painter) {
				Point dropPoint = canvas.toControl(event.x, event.y);
				long time = waveformCanvas.getTimeForOffset(dropPoint.x);
				final Long oldVal = painter.getTime();
				painter.setTime(time);
				if (painter.id < 0) {
					pcs.firePropertyChange(CURSOR_PROPERTY, oldVal, time);
				} else {
					pcs.firePropertyChange(MARKER_PROPERTY, oldVal, time);
					pcs.firePropertyChange(MARKER_PROPERTY + painter.id, oldVal, time);
				}
				canvas.getDisplay().asyncExec(() -> {
					if (!canvas.isDisposed()) {
						canvas.redraw();
						updateValueList();
					}
				});
			}
		});

	}

	/*
	 * (non-Javadoc)
	 * 
	 * @see
	 * com.minres.scviewer.database.swt.IWaveformPanel#addPropertyChangeListener(
	 * java.beans.PropertyChangeListener)
	 */
	@Override
	public void addPropertyChangeListener(PropertyChangeListener listener) {
		this.pcs.addPropertyChangeListener(listener);
	}

	/*
	 * (non-Javadoc)
	 * 
	 * @see
	 * com.minres.scviewer.database.swt.IWaveformPanel#addPropertyChangeListener(
	 * java.lang.String, java.beans.PropertyChangeListener)
	 */
	@Override
	public void addPropertyChangeListener(String propertyName, PropertyChangeListener listener) {
		this.pcs.addPropertyChangeListener(propertyName, listener);
	}

	public PropertyChangeListener[] getPropertyChangeListeners() {
		return this.pcs.getPropertyChangeListeners();
	}

	public PropertyChangeListener[] getPropertyChangeListeners(String propertyName) {
		return this.pcs.getPropertyChangeListeners(propertyName);
	}

	/*
	 * (non-Javadoc)
	 * 
	 * @see
	 * com.minres.scviewer.database.swt.IWaveformPanel#removePropertyChangeListener(
	 * java.beans.PropertyChangeListener)
	 */
	@Override
	public void removePropertyChangeListener(PropertyChangeListener listener) {
		this.pcs.removePropertyChangeListener(listener);
	}

	/*
	 * (non-Javadoc)
	 * 
	 * @see
	 * com.minres.scviewer.database.swt.IWaveformPanel#removePropertyChangeListener(
	 * java.lang.String, java.beans.PropertyChangeListener)
	 */
	@Override
	public void removePropertyChangeListener(String propertyName, PropertyChangeListener listener) {
		this.pcs.removePropertyChangeListener(propertyName, listener);
	}

	public boolean hasListeners(String propertyName) {
		return this.pcs.hasListeners(propertyName);
	}

	@Override
	public void scrollHorizontal(int percent) {
		if (percent < -100)
			percent = -100;
		if (percent > 100)
			percent = 100;
		long minTime = waveformCanvas.getMinVisibleTime();
		long duration = waveformCanvas.getMaxVisibleTime()-minTime;
		long diff = (duration * percent) / 100;
		waveformCanvas.setMinVisibleTime(minTime+diff);
	}

	@Override
	public void scrollTo(int pos) {
		long time = 0;
		switch(pos) {
		case IWaveformView.CURSOR_POS:
			time = getCursorTime();
			break;
		case IWaveformView.MARKER_POS:
			time = getMarkerTime(selectedMarker);
			break;
		default:
			break;
		}
		waveformCanvas.centerAt(time);
	}

	public void asyncUpdate(Widget widget) {
		if (widget.isDisposed()) return;
        com.minres.scviewer.database.ui.UiDispatch.async(waveformCanvas.uiDisplay, () -> {
            if (widget.isDisposed() || waveformCanvas.isDisposed()) return;
			waveformCanvas.redraw();
			updateValueList();
		});
	}

	/// probably not the way it should be done
	@Override
	public void addDisposeListener(DisposeListener listener) {
		waveformCanvas.addDisposeListener(listener);
	}

	@Override
	public void addEventListner(IWaveformviewEventListener listener) {
		if(!eventListener.contains(listener)) {
			eventListener.add(listener);
		}
	}
	
	@Override
	public void removeEventListner(IWaveformviewEventListener listener) {
		if(eventListener.contains(listener)) {
			eventListener.remove(listener);
		}
	}

    private void applySurfaceColors(Control control) {
        control.setForeground(styleProvider.getControlForeground());
        control.setBackground(control instanceof SashForm ? styleProvider.getSashColor()
                : control instanceof Label && (control.getStyle() & SWT.SEPARATOR) != 0
                        ? styleProvider.getControlSeparator() : styleProvider.getControlBackground());
        if (control instanceof Composite composite)
            for (Control child : composite.getChildren()) applySurfaceColors(child);
        control.redraw();
    }

	@Override
	public void setStyleProvider(IWaveformStyleProvider styleProvider) {
		this.styleProvider = styleProvider;
        toolTipHandler.hide();
        applySurfaceColors(top);
		waveformCanvas.setStyleProvider(styleProvider);
		update();
	}

	@Override
	public TrackEntry addWaveform(IWaveform waveform, int idx) {
		TrackEntry e = new TrackEntry(waveform, styleProvider);
		if (idx < 0)
			getStreamList().add(e);
		else
			getStreamList().add(idx, e);
		return e;
	}
	
	public boolean waveformsContainsTx() {
		return TrackEntry.visibleTracks(streams).stream().filter(e -> e.waveform.getType().isTransaction()).findFirst().isPresent();
	}

	@Override
	public IWaveformZoom getWaveformZoom() {
		return waveformCanvas;
	}
}
