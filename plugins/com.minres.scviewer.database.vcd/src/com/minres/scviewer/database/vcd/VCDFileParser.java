/*******************************************************************************
 * Copyright (c) 2015-2026 MINRES Technologies GmbH and others.
 *
 * SPDX-License-Identifier: EPL-1.0
 *
 * Contributors:
 *     MINRES Technologies GmbH - initial API and implementation
 *******************************************************************************/
package com.minres.scviewer.database.vcd;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.util.HashMap;
import java.util.concurrent.CancellationException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.minres.scviewer.database.BitValue;
import com.minres.scviewer.database.BitVector;
import com.minres.scviewer.database.IWaveformDb;
import com.minres.scviewer.database.InputFormatException;
import com.minres.scviewer.database.ReadCancellation;

class VCDFileParser {
	private StreamTokenizer tokenizer;
	private IVCDDatabaseBuilder traceBuilder;
	private HashMap<String, Integer> nameToNetMap = new HashMap<>();
	private long timeScaleFactor = 1;
	private static final Pattern TIMESCALE = Pattern.compile("(1|10|100)(fs|ps|ns|us|ms|s)");
	private boolean stripNetWidth;
	private boolean replaceColon;
	long currentTime;

	public VCDFileParser(boolean stripNetWidth) {
		this.stripNetWidth=stripNetWidth;
		this.replaceColon=false;
	}

	public boolean load(InputStream is, IVCDDatabaseBuilder builder) throws InputFormatException {
		tokenizer = new StreamTokenizer(new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8)));
		tokenizer.resetSyntax();
		tokenizer.wordChars(33, 126);
		tokenizer.whitespaceChars('\r', '\r');
		tokenizer.whitespaceChars('\n', '\n');
		tokenizer.whitespaceChars(' ', ' ');
		tokenizer.whitespaceChars('\t', '\t');
		try {
			traceBuilder = builder;
			currentTime=0;
			while (parseDefinition());
			while (parseTransition());
			return true;
		} catch (CancellationException exc) {
			throw exc;
		} catch (IOException | ParseException | IllegalArgumentException | ArithmeticException exc) {
			throw new InputFormatException("Cannot parse VCD at line " + tokenizer.lineno() + ": " + exc.getMessage(), exc);
		}
	}

	private void parseScope() throws IOException, ParseException {
		nextToken(); // Scope type (ignore)
		nextToken();
		traceBuilder.enterModule(tokenizer.sval);
		match("$end");
	}

	private void parseUpscope() throws IOException, ParseException {
		match("$end");
		traceBuilder.exitModule();
	}

	private void parseVar() throws IOException {
		nextToken(); // type
		String type = tokenizer.sval;
		nextToken(); // size
		int width = Integer.parseInt(tokenizer.sval);
		if("real".equals(type))
			width=0;
		nextToken();
		String id = tokenizer.sval;
		nextToken();
		StringBuilder sb = new StringBuilder();
		sb.append(tokenizer.sval);
		while (nextToken() && !tokenizer.sval.equals("$end")) {
			sb.append(tokenizer.sval);
		}
		String netName = sb.toString();
		Integer net = nameToNetMap.get(id);
		if (net == null) { // We've never seen this net before
			int openBracket = netName.indexOf('[');
			if(stripNetWidth){
				if (openBracket != -1) netName = netName.substring(0, openBracket);
				openBracket = -1;
			}
			if(replaceColon) {
				if (openBracket != -1) {
					netName = netName.substring(0, openBracket).replace(":", ".")+netName.substring(openBracket);
				} else
					netName=netName.replace(":", ".");
			}
			nameToNetMap.put(id, traceBuilder.newNet(netName, -1, width));
		} else {
			// Shares data with existing net. Add as clone.
			traceBuilder.newNet(netName, net, width);
		}
	}

	private void parseComment() throws IOException {
		StringBuilder comment = new StringBuilder();
		while (nextToken()) {
			if ("$end".equals(tokenizer.sval)) {
				replaceColon |= comment.toString().contains("ARTERIS Architecture");
				return;
			}
			comment.append(' ').append(tokenizer.sval);
		}
		throw new EOFException("Unterminated VCD comment");
	}

	private void parseTimescale() throws IOException, ParseException {
		StringBuilder value = new StringBuilder();
		while (nextToken() && !"$end".equals(tokenizer.sval)) value.append(tokenizer.sval);
		Matcher scale = TIMESCALE.matcher(value);
		if (!"$end".equals(tokenizer.sval) || !scale.matches())
			throw new ParseException("Invalid or incomplete timescale: " + value, tokenizer.lineno());
		int exponent = switch (scale.group(2)) {
			case "fs" -> -15;
			case "ps" -> -12;
			case "ns" -> -9;
			case "us" -> -6;
			case "ms" -> -3;
			default -> 0;
		};
		timeScaleFactor = Long.parseLong(scale.group(1));
		for (int i = IWaveformDb.databaseTimeScale; i < exponent; i++)
			timeScaleFactor = Math.multiplyExact(timeScaleFactor, 10);
	}

	private boolean parseDefinition() throws IOException, ParseException {
		if (!nextToken()) throw new ParseException("Missing $enddefinitions", tokenizer.lineno());
		if (tokenizer.sval.equals("$scope"))
			parseScope();
		else if (tokenizer.sval.equals("$var"))
			parseVar();
		else if (tokenizer.sval.equals("$upscope"))
			parseUpscope();
		else if (tokenizer.sval.equals("$timescale"))
			parseTimescale();
		else if (tokenizer.sval.equals("$comment")) 
			parseComment();
		else if (tokenizer.sval.equals("$enddefinitions")) {
			match("$end");
			return false;
		} else do {
			if (!nextToken()) throw new EOFException("Unterminated VCD definition");
		} while (!tokenizer.sval.equals("$end"));

		return true;
	}

	private boolean parseTransition() throws IOException {
		if (!nextToken()) return false;
		if (tokenizer.sval.charAt(0) == '#') {	// If the line begins with a #, this is a timestamp.
			currentTime = Math.multiplyExact(Long.parseLong(tokenizer.sval.substring(1)), timeScaleFactor);
		} else {
			if(tokenizer.sval.equals("$comment")){
				do {
					if (!nextToken()) return false;
				} while (!tokenizer.sval.equals("$end"));
				return true;
			}
			if (tokenizer.sval.equals("$dumpvars") || tokenizer.sval.equals("$end"))
				return true;
			String value;
			String id;
			if (tokenizer.sval.charAt(0) == 'b' || tokenizer.sval.charAt(0) == 'r') {
				// Multiple value net. Value appears first, followed by space, then identifier
				value = tokenizer.sval.substring(1);
				nextToken();
				id = tokenizer.sval;
			} else {
				// Single value net. identifier first, then value, no space.
				value = tokenizer.sval.substring(0, 1);
				id = tokenizer.sval.substring(1);
			}

			Integer net = nameToNetMap.get(id);
			if (net == null) 
				return true;

			int netWidth = traceBuilder.getNetWidth(net);
			if(netWidth==0) {
				if("nan".equals(value))
					traceBuilder.appendTransition(net, currentTime, Double.NaN);
				else
					traceBuilder.appendTransition(net, currentTime, Double.parseDouble(value));
			} else {
				BitVector decodedValues;
				if (value.equals("z") && netWidth > 1) {
					decodedValues = new BitVector(netWidth);
					for (int i = 0; i < netWidth; i++)
						decodedValues.setValue(i, BitValue.Z);
				} else if (value.equals("x") && netWidth > 1) {
					decodedValues = new BitVector(netWidth);
					for (int i = 0; i < netWidth; i++)
						decodedValues.setValue(i, BitValue.X);
				} else {
					decodedValues = BitVector.fromString(netWidth, value);
				}
				traceBuilder.appendTransition(net, currentTime, decodedValues);
			}
		}
		return true;
	}

	private void match(String value) throws ParseException, IOException {
		nextToken();
		if (!value.equals(tokenizer.sval))
			throw new ParseException("Line "+tokenizer.lineno()+": parse error, expected "+value+" got "+tokenizer.sval, tokenizer.lineno());
	}

	private boolean nextToken() throws IOException {
		ReadCancellation.check();
		return tokenizer.nextToken() != StreamTokenizer.TT_EOF;
	}

}
