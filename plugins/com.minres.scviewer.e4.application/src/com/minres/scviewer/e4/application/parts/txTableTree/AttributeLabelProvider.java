/*******************************************************************************
 * Copyright (c) 2020-2026 MINRES Technologies GmbH and others.
 *
 * SPDX-License-Identifier: EPL-1.0
 *
 * Contributors:
 *     MINRES Technologies GmbH - initial API and implementation
 *******************************************************************************/
package com.minres.scviewer.e4.application.parts.txTableTree;

import java.util.List;
import java.util.stream.Collectors;

import org.eclipse.jface.viewers.LabelProvider;
import org.eclipse.jface.viewers.StyledString;
import org.eclipse.jface.viewers.DelegatingStyledCellLabelProvider.IStyledLabelProvider;

import com.minres.scviewer.database.DataType;
import com.minres.scviewer.database.tx.ITx;
import com.minres.scviewer.database.tx.ITxAttribute;
import com.minres.scviewer.database.tx.ITxRelation;
import com.minres.scviewer.e4.application.Messages;
import com.minres.scviewer.e4.application.parts.WaveformViewer;

/**
 * The Class AttributeLabelProvider.
 */
public class AttributeLabelProvider extends LabelProvider implements IStyledLabelProvider {
    private com.minres.scviewer.database.ui.AsyncTransactionData data;
    private List<ITxAttribute> attributes(ITx tx) {
        var display = org.eclipse.swt.widgets.Display.getCurrent();
        // Headless consumers are already on a worker and can read synchronously.
        if (display == null) return tx.getAttributes();
        if (data == null) data = new com.minres.scviewer.database.ui.AsyncTransactionData(
                task -> com.minres.scviewer.database.ui.UiDispatch.async(display, task),
                changed -> fireLabelProviderChanged(new org.eclipse.jface.viewers.LabelProviderChangedEvent(this, changed)), false);
        return data.get(tx).attributes();
    }
    public void reset() { if (data != null) data.close(); data = null; }
    @Override public void dispose() { reset(); super.dispose(); }


	/**
	 * 
	 */
	private final WaveformViewer waveformViewerPart;

	/** The field. */
	final int field;

	/** The Constant NAME. */
	public static final int NAME=0;

	/** The Constant TYPE. */
	public static final int TYPE=1;

	/** The Constant VALUE. */
	public static final int VALUE=2;

	/** The Constant VALUE. */
	public static final int TX_TIME=3;

	String showProp;

	public String getShowProp() {
		return showProp;
	}

	public void setShowProp(String showProp) {
		this.showProp = showProp;
	}

	/**
	 * Instantiates a new attribute label provider.
	 *
	 * @param field the field
	 * @param transactionDetails TODO
	 */
	public  AttributeLabelProvider(WaveformViewer waveformViewerPart, int field) {
		this.waveformViewerPart = waveformViewerPart;
		this.field=field;
	}

	/* (non-Javadoc)
	 * @see org.eclipse.jface.viewers.DelegatingStyledCellLabelProvider.IStyledLabelProvider#getStyledText(java.lang.Object)
	 */
	@Override
	public StyledString getStyledText(Object element) {
        ITx transaction = element instanceof ITx tx ? tx
                : element instanceof TransactionTreeNode node ? node.element : null;
        if (transaction != null && showProp != null && (field == TYPE || field == VALUE)
                && org.eclipse.swt.widgets.Display.getCurrent() != null) {
            attributes(transaction); // Schedule once; failures remain visible until reset/retry.
            var snapshot = data.get(transaction);
            if (snapshot.state() == com.minres.scviewer.database.ui.AsyncTransactionData.State.FAILED)
                return new StyledString("Cannot load attributes", StyledString.QUALIFIER_STYLER);
            if (snapshot.state() == com.minres.scviewer.database.ui.AsyncTransactionData.State.LOADING)
                return new StyledString("Loading…", StyledString.QUALIFIER_STYLER);
        }
		if(element instanceof ITx) {
			ITx iTx = (ITx) element;
			switch(field){
			case NAME:
				return new StyledString(String.format("%d", iTx.getId()));
			case TX_TIME:
				return new StyledString(waveformViewerPart.getScaledTime(iTx.getBeginTime()));
			case TYPE:
				if(showProp!=null){
					List<ITxAttribute> res = attributes(iTx).stream().filter(a -> showProp.equals(a.getName())).collect(Collectors.toList());
					if(res.size()==1)
						return new StyledString(res.get(0).getDataType().toString());
				}
				return new StyledString("");
			case VALUE:
				if(showProp!=null){
					List<ITxAttribute> res = attributes(iTx).stream().filter(a -> showProp.equals(a.getName())).collect(Collectors.toList());
					if(res.size()==1)
						return getAttrValueAsStyledString(res.get(0));
				}
				return new StyledString("");
			}
		} else {
			switch(field){
			case NAME:
				if (element instanceof ITxAttribute) {
					ITxAttribute attribute = (ITxAttribute) element;
					String[] tokens = attribute.getName().split("\\.");
					return new StyledString(tokens[tokens.length-1]);
				}else if (element instanceof ITxRelation) {
					return new StyledString(Messages.TransactionDetails_4);
				}else if(element instanceof Object[]){
					Object[] elements = (Object[]) element;
					return new StyledString(elements[field].toString());
				} else 
					return new StyledString(element.toString());
			case TYPE:
				if(element instanceof TransactionTreeNode) {
					if(showProp!=null){
						ITx iTx = ((TransactionTreeNode) element).element;
						List<ITxAttribute> res = attributes(iTx).stream().filter(a -> showProp.equals(a.getName())).collect(Collectors.toList());
						if(res.size()==1)
							return new StyledString(res.get(0).getDataType().toString());
					}
					return new StyledString("");
				} else if (element instanceof ITxAttribute) {
					ITxAttribute attribute = (ITxAttribute) element;
					return new StyledString(attribute.getDataType().toString());
				} else if(element instanceof Object[]){
					Object[] elements = (Object[]) element;
					return new StyledString(elements[field].toString());
				} else 
					return new StyledString("");					 //$NON-NLS-1$
			case TX_TIME:
				if(element instanceof TransactionTreeNode) {
					ITx iTx = ((TransactionTreeNode) element).element;
					return new StyledString(waveformViewerPart.getScaledTime(iTx.getBeginTime()));
				}
			case VALUE:
				if(element instanceof TransactionTreeNode) {
					if(showProp!=null){
						ITx iTx = ((TransactionTreeNode) element).element;
						List<ITxAttribute> res = attributes(iTx).stream().filter(a -> showProp.equals(a.getName())).collect(Collectors.toList());
						if(res.size()==1)
							return getAttrValueAsStyledString(res.get(0));
					}
					return new StyledString("");
				} else if (element instanceof ITxAttribute) {
					ITxAttribute attribute = (ITxAttribute) element;
					return getAttrValueAsStyledString(attribute);
				} else if(element instanceof Object[]){
					Object[] elements = (Object[]) element;
					Object o = elements[field];
					if(o instanceof ITx) {
						ITx tx = (ITx)o;
						if(tx.getBeginTime()<0)
							return new StyledString(this.txToString(tx));
						else
							return new StyledString(this.txToString(tx)+" ("+tx.getStream().getFullName()+")");
					} else
						return new StyledString(o.toString());
				} else if(element instanceof ITx){
					return new StyledString(this.txToString((ITx) element));
				}
			}
		}
		return new StyledString("");					 //$NON-NLS-1$
	}

	public StyledString getAttrValueAsStyledString(ITxAttribute attribute) {
		String value = attribute.getValue().toString();
		if((DataType.UNSIGNED == attribute.getDataType() || DataType.INTEGER==attribute.getDataType()) && !"0".equals(value)) {
			try {
				value += " [0x"+Long.toHexString(Long.parseLong(attribute.getValue().toString()))+"]";
			} catch(NumberFormatException e) { }
		}
		return new StyledString(value);
	}
	/**
	 * Tx to string.
	 *
	 * @param tx the tx
	 * @return the string
	 */
	String txToString(ITx tx){
		StringBuilder sb = new StringBuilder();
		sb.append("tx#").append(tx.getId());
		if(tx.getBeginTime()>=0 && tx.getEndTime()>=0) {
			sb.append("[").append(timeToString(tx.getBeginTime())); //$NON-NLS-1$ //$NON-NLS-2$
			sb.append(" - ").append(timeToString(tx.getEndTime())).append("]"); //$NON-NLS-1$ //$NON-NLS-2$
		} else {
			sb.append("[not visible]");
		}
		return sb.toString();
	}

	/**
	 * Time to string.
	 *
	 * @param time the time
	 * @return the string
	 */
	String timeToString(Long time){
		return waveformViewerPart.getScaledTime(time);
	}

}