
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileWriter;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Scanner;

public class Main {

    public static void main(String[] args) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 9091), 0);
        server.createContext("/", new XmlHandler());
        server.start();
        System.out.println("Server started: http://127.0.0.1:9091");
    }

    static class XmlHandler implements HttpHandler {

        public void handle(HttpExchange exchange) {
            try {
                InputStream inputStream = exchange.getRequestBody();
                Scanner scanner = new Scanner(inputStream, "UTF-8");
                String xml = "";

                while (scanner.hasNextLine()) {
                    xml = xml + scanner.nextLine() + "\n";
                }
                scanner.close();

                DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
                DocumentBuilder builder = factory.newDocumentBuilder();
                byte[] bytes = xml.getBytes("UTF-8");
                ByteArrayInputStream stream = new ByteArrayInputStream(bytes);
                Document doc = builder.parse(stream);
                doc.getDocumentElement().normalize();

                Element data = doc.getDocumentElement();
                String type = getChildText(data, "Type");
                Element creation = getChild(data, "Creation");
                String fullDate = getChildText(creation, "Date");
                String date = fullDate.substring(0, 10);

                String json = xmlToJson(data);

                saveToFile(type, date, json);

                byte[] answer = json.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, answer.length);
                OutputStream outputStream = exchange.getResponseBody();
                outputStream.write(answer);
                outputStream.close();

            } catch (Exception e) {
                e.printStackTrace();
                try {
                    String err = "error";
                    exchange.sendResponseHeaders(400, err.length());
                    OutputStream outputStream = exchange.getResponseBody();
                    outputStream.write(err.getBytes());
                    outputStream.close();
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
            }
        }
    }

    static Element getChild(Element parent, String name) {
        NodeList list = parent.getChildNodes();
        for (int i = 0; i < list.getLength(); i++) {
            Node node = list.item(i);
            if (node.getNodeType() == Node.ELEMENT_NODE && node.getNodeName().equals(name)) {
                return (Element) node;
            }
        }
        return null;
    }

    static String getChildText(Element parent, String name) {
        Element el = getChild(parent, name);
        if (el == null) {
            return "";
        }
        return el.getTextContent();
    }

    static String xmlToJson(Element data) {
        String json = "{\n";
        json = json + "\"Data\": " + elementToJson(data, 1) + "\n";
        json = json + "}";
        return json;
    }

    static String elementToJson(Element el, int level) {
        ArrayList<Element> children = new ArrayList<Element>();
        NodeList list = el.getChildNodes();
        for (int i = 0; i < list.getLength(); i++) {
            Node node = list.item(i);
            if (node.getNodeType() == Node.ELEMENT_NODE) {
                children.add((Element) node);
            }
        }

        if (children.size() == 0) {
            return "\"" + escape(el.getTextContent()) + "\"";
        }

        String space = "";
        for (int i = 0; i < level; i++) {
            space = space + "  ";
        }
        String space2 = space + "  ";

        String json = "{\n";
        for (int i = 0; i < children.size(); i++) {
            Element child = children.get(i);
            json = json + space2 + "\"" + child.getNodeName() + "\": " + elementToJson(child, level + 1);
            if (i < children.size() - 1) {
                json = json + ",";
            }
            json = json + "\n";
        }
        json = json + space + "}";
        return json;
    }

    static String escape(String text) {
        String result = "";
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '"') {
                result = result + "\\\"";
            } else if (c == '\\') {
                result = result + "\\\\";
            } else if (c == '\n') {
                result = result + "\\n";
            } else {
                result = result + c;
            }
        }
        return result;
    }

    static synchronized void saveToFile(String type, String date, String json) throws Exception {
        String fileName = type + "-" + date + ".log";
        File file = new File(fileName);

        ArrayList<String> records = new ArrayList<String>();
        int count = 0;

        if (file.exists()) {
            Scanner scanner = new Scanner(file, "UTF-8");
            if (scanner.hasNextLine()) {
                count = Integer.parseInt(scanner.nextLine().trim());
            }
            while (scanner.hasNextLine()) {
                records.add(scanner.nextLine());
            }
            scanner.close();
        }

        String oneLine = json.replace("\n", "");
        records.add(oneLine);
        count = count + 1;

        FileWriter writer = new FileWriter(file);
        writer.write(count + "\n");
        for (int i = 0; i < records.size(); i++) {
            writer.write(records.get(i) + "\n");
        }
        writer.close();

        System.out.println("saved to " + fileName + ", count = " + count);
    }
}
