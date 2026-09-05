/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.apache.fesod.sheet.read.builder.ExcelReaderBuilder
 *  org.apache.fesod.sheet.read.builder.ExcelReaderSheetBuilder
 *  org.apache.fesod.sheet.read.listener.ReadListener
 *  org.apache.fesod.sheet.write.builder.ExcelWriterBuilder
 *  org.apache.fesod.sheet.write.builder.ExcelWriterSheetBuilder
 *  org.apache.fesod.sheet.write.builder.ExcelWriterTableBuilder
 */
package org.apache.fesod.sheet;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import org.apache.fesod.sheet.read.builder.ExcelReaderBuilder;
import org.apache.fesod.sheet.read.builder.ExcelReaderSheetBuilder;
import org.apache.fesod.sheet.read.listener.ReadListener;
import org.apache.fesod.sheet.write.builder.ExcelWriterBuilder;
import org.apache.fesod.sheet.write.builder.ExcelWriterSheetBuilder;
import org.apache.fesod.sheet.write.builder.ExcelWriterTableBuilder;

public class FesodSheet {
    public static ExcelWriterBuilder write() {
        return new ExcelWriterBuilder();
    }

    public static ExcelWriterBuilder write(File file) {
        return FesodSheet.write(file, null);
    }

    public static ExcelWriterBuilder write(File file, Class head) {
        return (ExcelWriterBuilder)new ExcelWriterBuilder().file(file).headIfNotNull(head);
    }

    public static ExcelWriterBuilder write(String pathName) {
        return FesodSheet.write(pathName, null);
    }

    public static ExcelWriterBuilder write(String pathName, Class head) {
        return (ExcelWriterBuilder)new ExcelWriterBuilder().file(pathName).headIfNotNull(head);
    }

    public static ExcelWriterBuilder write(OutputStream outputStream) {
        return FesodSheet.write(outputStream, null);
    }

    public static ExcelWriterBuilder write(OutputStream outputStream, Class head) {
        return (ExcelWriterBuilder)new ExcelWriterBuilder().file(outputStream).headIfNotNull(head);
    }

    public static ExcelWriterSheetBuilder writerSheet() {
        return FesodSheet.writerSheet(null, null);
    }

    public static ExcelWriterSheetBuilder writerSheet(Integer sheetNo) {
        return FesodSheet.writerSheet(sheetNo, null);
    }

    public static ExcelWriterSheetBuilder writerSheet(String sheetName) {
        return FesodSheet.writerSheet(null, sheetName);
    }

    public static ExcelWriterSheetBuilder writerSheet(Integer sheetNo, String sheetName) {
        return new ExcelWriterSheetBuilder().sheetNoIfNotNull(sheetNo).sheetNameIfNotNull(sheetName);
    }

    public static ExcelWriterTableBuilder writerTable() {
        return FesodSheet.writerTable(null);
    }

    public static ExcelWriterTableBuilder writerTable(Integer tableNo) {
        return new ExcelWriterTableBuilder().tableNoIfNotNull(tableNo);
    }

    public static ExcelReaderBuilder read() {
        return new ExcelReaderBuilder();
    }

    public static ExcelReaderBuilder read(File file) {
        return FesodSheet.read(file, null, null);
    }

    public static ExcelReaderBuilder read(File file, ReadListener readListener) {
        return FesodSheet.read(file, null, readListener);
    }

    public static ExcelReaderBuilder read(File file, Class head, ReadListener readListener) {
        return (ExcelReaderBuilder)((ExcelReaderBuilder)new ExcelReaderBuilder().file(file).headIfNotNull(head)).registerReadListenerIfNotNull(readListener);
    }

    public static ExcelReaderBuilder read(String pathName) {
        return FesodSheet.read(pathName, null, null);
    }

    public static ExcelReaderBuilder read(String pathName, ReadListener readListener) {
        return FesodSheet.read(pathName, null, readListener);
    }

    public static ExcelReaderBuilder read(String pathName, Class head, ReadListener readListener) {
        return (ExcelReaderBuilder)((ExcelReaderBuilder)new ExcelReaderBuilder().file(pathName).headIfNotNull(head)).registerReadListenerIfNotNull(readListener);
    }

    public static ExcelReaderBuilder read(InputStream inputStream) {
        return FesodSheet.read(inputStream, null, null);
    }

    public static ExcelReaderBuilder read(InputStream inputStream, ReadListener readListener) {
        return FesodSheet.read(inputStream, null, readListener);
    }

    public static ExcelReaderBuilder read(InputStream inputStream, Class head, ReadListener readListener) {
        return (ExcelReaderBuilder)((ExcelReaderBuilder)new ExcelReaderBuilder().file(inputStream).headIfNotNull(head)).registerReadListenerIfNotNull(readListener);
    }

    public static ExcelReaderSheetBuilder readSheet() {
        return FesodSheet.readSheet(null, null);
    }

    public static ExcelReaderSheetBuilder readSheet(Integer sheetNo) {
        return FesodSheet.readSheet(sheetNo, null);
    }

    public static ExcelReaderSheetBuilder readSheet(String sheetName) {
        return FesodSheet.readSheet(null, sheetName);
    }

    public static ExcelReaderSheetBuilder readSheet(Integer sheetNo, String sheetName) {
        return FesodSheet.readSheet(sheetNo, sheetName, null);
    }

    public static ExcelReaderSheetBuilder readSheet(Integer sheetNo, String sheetName, Integer numRows) {
        return new ExcelReaderSheetBuilder().sheetNoIfNotNull(sheetNo).sheetNameIfNotNull(sheetName).numRowsIfNotNull(numRows);
    }
}
