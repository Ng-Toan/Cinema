package com.ngtoan.cinema.application.reporting;
import java.util.*;import java.time.*;import java.math.*;import java.io.*;import java.nio.charset.StandardCharsets;import java.util.zip.*;
import com.ngtoan.cinema.application.movies.Movies;

/** Small OOXML export using the JDK ZIP/XML formats; every text cell is an inline string, never a formula. */
public final class ReportWorkbook {
    private ReportWorkbook(){}
    public record Table(String title, List<String> labels, List<String> columns, List<Map<String,Object>> rows) {}

    public static byte[] write(List<String> notes,List<String> labels,List<String> columns,List<Map<String,Object>> rows) {
        return write(notes, new Table(null, labels, columns, rows));
    }

    public static byte[] write(List<String> notes,Table... tables){try{
        var output=new ByteArrayOutputStream();try(var zip=new ZipOutputStream(output,StandardCharsets.UTF_8)){
            add(zip,"[Content_Types].xml","<?xml version=\"1.0\" encoding=\"UTF-8\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/><Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/><Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/></Types>");
            add(zip,"_rels/.rels","<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>");
            add(zip,"xl/workbook.xml","<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets><sheet name=\"Cinema\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");
            add(zip,"xl/_rels/workbook.xml.rels","<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/><Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/></Relationships>");
            add(zip,"xl/styles.xml","<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><numFmts count=\"2\"><numFmt numFmtId=\"164\" formatCode=\"#,##0.00 &quot;VND&quot;\"/><numFmt numFmtId=\"165\" formatCode=\"dd/mm/yyyy hh:mm\"/></numFmts><fonts count=\"1\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts><fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill></fills><borders count=\"1\"><border/></borders><cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs><cellXfs count=\"3\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/><xf numFmtId=\"164\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\"/><xf numFmtId=\"165\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\"/></cellXfs><cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles></styleSheet>");
            var sheet=new StringBuilder("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><cols><col min=\"1\" max=\"20\" width=\"25\" customWidth=\"1\"/></cols><sheetData>");int index=1;
            for(String note:notes){sheet.append("<row r=\"").append(index++).append("\">");text(sheet,note);sheet.append("</row>");}
            for (Table table : tables) {
                if (table.title() != null) {
                    sheet.append("<row r=\"").append(++index).append("\">");
                    text(sheet, table.title());
                    sheet.append("</row>");
                    index++;
                }
                sheet.append("<row r=\"").append(index++).append("\">");
                table.labels().forEach(label -> text(sheet, label));
                sheet.append("</row>");
                for (var row : table.rows()) {
                    sheet.append("<row r=\"").append(index++).append("\">");
                    for(String key:table.columns()){Object value=row.get(key);if(value==null)sheet.append("<c/>");else if(value instanceof Number n){BigDecimal decimal=new BigDecimal(n.toString());if(decimal.stripTrailingZeros().precision()>15)throw new Movies.Failure(422,"excel_precision","Số liệu vượt độ chính xác 15 chữ số của Excel; hãy thu hẹp bộ lọc.");sheet.append("<c s=\"").append(key.toLowerCase(Locale.ROOT).matches(".*(amount|collected|refunded|net|sales|receipts$|refunds$).*")&&!key.equals("receipts")?1:0).append("\"><v>").append(decimal.toPlainString()).append("</v></c>");}else if(key.endsWith("At")||key.equals("period")){var at=key.equals("period")?LocalDate.parse(value.toString().length()==7?value+"-01":value.toString()).atStartOfDay(ZoneOffset.UTC).toInstant():Instant.parse(value.toString());BigDecimal serial=BigDecimal.valueOf(java.time.temporal.ChronoUnit.DAYS.between(LocalDate.of(1899,12,30),at.atOffset(ZoneOffset.UTC).toLocalDate())).add(BigDecimal.valueOf(at.atOffset(ZoneOffset.UTC).toLocalTime().toSecondOfDay()).divide(BigDecimal.valueOf(86400),10,RoundingMode.HALF_UP));sheet.append("<c s=\"2\"><v>").append(serial.toPlainString()).append("</v></c>");}else text(sheet,value.toString());}sheet.append("</row>");
                }
            }
            sheet.append("</sheetData></worksheet>");add(zip,"xl/worksheets/sheet1.xml",sheet.toString());
        }return output.toByteArray();
    }catch(IOException e){throw new IllegalStateException("Cannot create report workbook",e);}}
    private static void text(StringBuilder s,String value){String clean=value.replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]","");if(clean.stripLeading().matches("(?s)^[=+@-].*"))clean="'"+clean.stripLeading();s.append("<c t=\"inlineStr\"><is><t xml:space=\"preserve\">").append(clean.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;")).append("</t></is></c>");}
    private static void add(ZipOutputStream zip,String name,String text)throws IOException{zip.putNextEntry(new ZipEntry(name));zip.write(text.getBytes(StandardCharsets.UTF_8));zip.closeEntry();}
}
