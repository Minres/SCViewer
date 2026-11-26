/*******************************************************************************
 * Copyright (c) 2015-2026 MINRES Technologies GmbH and others.
 *
 * SPDX-License-Identifier: EPL-1.0
 *
 * Contributors:
 *     MINRES Technologies GmbH - initial API and implementation
 *******************************************************************************/
package com.minres.scviewer.database.ui.swt.internal;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Path;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Display;

import com.minres.scviewer.database.IWaveform;
import com.minres.scviewer.database.RelationType;
import com.minres.scviewer.database.tx.ITx;
import com.minres.scviewer.database.tx.ITxEvent;
import com.minres.scviewer.database.tx.ITxRelation;
import com.minres.scviewer.database.ui.WaveformColors;

public class ArrowPainter implements IPainter {
	
	private static final float X_CTRL_OFFSET = 50;

	private int yCtrlOffset = 30;

	private final WaveformCanvas waveCanvas;

	private ITx tx;

	private List<LinkEntry> iRect = new LinkedList<>();

	private List<LinkEntry> oRect = new LinkedList<>();

	private Rectangle txRectangle;

	private RelationType highlightType;

	private long selectionOffset;
	
	long scaleFactor;

	public ArrowPainter(WaveformCanvas waveCanvas, RelationType relationType) {
		this.waveCanvas = waveCanvas;
		highlightType=relationType;
		updateSelection();
	}

	public RelationType getHighlightType() {
		return highlightType;
	}

	public void setHighlightType(RelationType highlightType) {
		this.highlightType = highlightType;
	}

	public ITx getTx() {
		return tx;
	}

	public void updateSelection() {
		tx = waveCanvas.currentSelectedTx;
		scaleFactor = waveCanvas.getScale();
		if (tx != null) {
			calculateGeometries();
		}
	}

    private Rectangle getBoundingBox(StreamPainter painter, ITx transaction) {
        // Use the same track-specific events and rows as StreamPainter. A generator
        // has its own concurrency layout, independent of its parent stream.
        var index = waveCanvas.intervals(painter.getStream());
        if (index == null) return null;
        int row = -1;
        for (ITxEvent event : index.overlapping(transaction.getBeginTime(), transaction.getBeginTime())) {
            ITx candidate = event.getTransaction();
            if (candidate == transaction || (candidate.getId() == transaction.getId()
                    && candidate.getStream() == transaction.getStream())) {
                row = event.getRowIndex();
                break;
            }
        }
        if (row < 0) return null;
        int laneHeight = waveCanvas.styleProvider.getTrackHeight();
        return new Rectangle((int) (transaction.getBeginTime() / scaleFactor),
                waveCanvas.rulerHeight + painter.getVerticalOffset() + laneHeight * row,
                (int) ((transaction.getEndTime() - transaction.getBeginTime()) / scaleFactor), laneHeight);
    }

    protected boolean calculateGeometries() {
        iRect.clear();
        oRect.clear();
        txRectangle = null;
        // The canvas's single-painter lookup deliberately cannot represent copies.
        // Index all laid-out occurrences; collapsed descendants have no painter.
        Map<IWaveform, List<StreamPainter>> painters = new HashMap<>();
        for (IWaveformPainter painter : waveCanvas.trackAreaPainter.trackVerticalOffset.values()) {
            if (painter instanceof StreamPainter streamPainter)
                painters.computeIfAbsent(streamPainter.getStream(), key -> new ArrayList<>()).add(streamPainter);
        }
        IWaveformPainter selected = waveCanvas.currentSelectedTrack == null ? null
                : waveCanvas.trackAreaPainter.getPainterFor(waveCanvas.currentSelectedTrack);
        StreamPainter source = selected instanceof StreamPainter streamPainter ? streamPainter : null;
        if (source == null) {
            var occurrences = painters.getOrDefault(tx.getGenerator(), List.of());
            if (occurrences.isEmpty()) occurrences = painters.getOrDefault(tx.getStream(), List.of());
            if (!occurrences.isEmpty()) source = occurrences.get(0);
        }
        if (source == null) return true;
        txRectangle = getBoundingBox(source, tx);
        // Pending waveform data schedules its own refresh. Never guess row zero.
        if (txRectangle == null) return true;
        var relations = waveCanvas.transactionData.get(tx);
        deriveGeom(relations.incoming(), iRect, false, painters);
        deriveGeom(relations.outgoing(), oRect, true, painters);
        return false;
    }

    private void deriveGeom(Collection<ITxRelation> relations, List<LinkEntry> result, boolean useTarget,
            Map<IWaveform, List<StreamPainter>> painters) {
        for (ITxRelation relation : relations) {
            ITx other = useTarget ? relation.getTarget() : relation.getSource();
            if (other == null || other.getBeginTime() < 0) continue;
            addOccurrences(other, relation.getRelationType(), painters.get(other.getStream()), result);
            if (!Objects.equals(other.getStream(), other.getGenerator()))
                addOccurrences(other, relation.getRelationType(), painters.get(other.getGenerator()), result);
        }
    }

    private void addOccurrences(ITx transaction, RelationType type, List<StreamPainter> painters, List<LinkEntry> result) {
        if (painters == null) return;
        for (StreamPainter painter : painters) {
            Rectangle bounds = getBoundingBox(painter, transaction);
            if (bounds != null) result.add(new LinkEntry(bounds, type));
        }
    }

	@Override
	public void paintArea(Projection proj, Rectangle clientRect) {
		yCtrlOffset = waveCanvas.styleProvider.getTrackHeight()/2;
		Color fgColor = waveCanvas.styleProvider.getColor(WaveformColors.REL_ARROW);
		Color highliteColor = waveCanvas.styleProvider.getColor(WaveformColors.REL_ARROW_HIGHLITE);

		if(tx==null) return;
		scaleFactor = waveCanvas.getScale();
		if(calculateGeometries())
			return;
		int correctionValue = (int)(selectionOffset);
		Rectangle correctedTargetRectangle = new Rectangle(txRectangle.x+correctionValue, txRectangle.y, txRectangle.width, txRectangle.height);
		for (LinkEntry entry : iRect) {
			Rectangle correctedRectangle = new Rectangle(entry.rectangle.x+correctionValue, entry.rectangle.y, entry.rectangle.width, entry.rectangle.height);
			drawArrow(proj, highlightType.equals(entry.relationType) ? highliteColor : fgColor,
					correctedRectangle, correctedTargetRectangle);
		}
		for (LinkEntry entry : oRect) {
			Rectangle correctedRectangle = new Rectangle(entry.rectangle.x+correctionValue, entry.rectangle.y, entry.rectangle.width, entry.rectangle.height);
			drawArrow(proj, highlightType.equals(entry.relationType) ? highliteColor : fgColor, correctedTargetRectangle,
					correctedRectangle);
		}
	}

	protected void drawArrow(Projection proj, Color fgColor, Rectangle srcRectangle, Rectangle tgtRectangle) {
		Point point1 = proj.project(new Point(srcRectangle.x, srcRectangle.y + srcRectangle.height / 2));
		Point point2 = proj.project(new Point(tgtRectangle.x, tgtRectangle.y + tgtRectangle.height / 2));
		int arrowTipOffset=yCtrlOffset/2;

		if (point2.x > point1.x + srcRectangle.width)
			point1.x += srcRectangle.width;
		if (point1.x > point2.x + tgtRectangle.width)
			point2.x += tgtRectangle.width;

		Point endPoint = new Point(point2.x-arrowTipOffset, point2.y);
		Path path = new Path(Display.getCurrent());
		path.moveTo(point1.x, point1.y);
		if (point1.y == point2.y) {
			Point center = new Point((point1.x + endPoint.x) / 2, point1.y - yCtrlOffset);
			path.cubicTo(point1.x + X_CTRL_OFFSET, point1.y, center.x - X_CTRL_OFFSET, center.y, center.x, center.y);
			path.cubicTo(center.x + X_CTRL_OFFSET, center.y, endPoint.x - X_CTRL_OFFSET, endPoint.y, endPoint.x, endPoint.y);
		} else
			path.cubicTo(point1.x + X_CTRL_OFFSET, point1.y, endPoint.x - X_CTRL_OFFSET, endPoint.y, endPoint.x, endPoint.y);
		path.lineTo(point2.x, point2.y);
		proj.setAntialias(SWT.ON);
		proj.setForeground(fgColor);
		proj.getGC().drawPath(path);
		path.dispose();
		// now draw the arrow head
		Color background = proj.getGC().getBackground();
		proj.setBackground(fgColor);
		proj.getGC().fillPolygon(new int[] {
				point2.x, point2.y,
				point2.x - arrowTipOffset, point2.y - 3*arrowTipOffset/5,
				point2.x - 3*arrowTipOffset/5, point2.y,
				point2.x - arrowTipOffset, point2.y + 3*arrowTipOffset/5 });
		proj.setBackground(background);

	}

	class LinkEntry {
		public final Rectangle rectangle;
		public final RelationType relationType;

		public LinkEntry(Rectangle rectangle, RelationType relationType) {
			super();
			this.rectangle = rectangle;
			this.relationType = relationType;
		}
	}

}
