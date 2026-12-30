package eg.gaweb.ai;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;
import javax.xml.stream.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.BAD_REQUEST;

final class DocumentText {
    static String extract(byte[] bytes, String type) {
        try {
            if ("text/plain".equals(type)) {
                String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
                if (!text.contains("\u0000")) return text;
            } else {
                try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
                    int budget = 2_000_000;
                    for (int i=0; i<100; i++) {
                        var entry = zip.getNextEntry();
                        if (entry == null) break;
                        var data = zip.readNBytes(budget+1);
                        budget -= data.length;
                        if (budget<0) break;
                        if (entry.getName().equals("word/document.xml")) return parse(data);
                    }
                }
            }
        } catch (IOException | XMLStreamException ignored) {
            throw new ResponseStatusException(BAD_REQUEST);
        }
        throw new ResponseStatusException(BAD_REQUEST);
    }

    private static String parse(byte[] xml) throws XMLStreamException {
        var factory = XMLInputFactory.newDefaultFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES,false);
        var reader = factory.createXMLStreamReader(new ByteArrayInputStream(xml));
        var plain = new StringBuilder();
        while (reader.hasNext()) {
            if (reader.next()==XMLStreamConstants.START_ELEMENT && "t".equals(reader.getLocalName())) {
                plain.append(reader.getElementText()).append(' ');
                if (plain.length()>16000) throw new ResponseStatusException(BAD_REQUEST);
            }
        }
        reader.close();
        return plain.toString();
    }
}
