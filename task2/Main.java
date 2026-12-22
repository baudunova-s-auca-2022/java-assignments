
import java.io.File;
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Scanner;

public class Main {

    public static void main(String[] args) throws Exception {
        File folder = new File("../task1");
        if (!folder.exists()) {
            folder = new File(".");
        }

        System.out.println("Reader started, folder: " + folder.getAbsolutePath());

        while (true) {
            processFiles(folder);
            Thread.sleep(1000);
        }
    }

    static void processFiles(File folder) throws Exception {
        File[] files = folder.listFiles();
        if (files == null) {
            return;
        }

        HashMap<String, Integer> progress = loadProgress(folder);

        for (int i = 0; i < files.length; i++) {
            File file = files[i];
            String name = file.getName();
            if (!isSourceFile(name)) {
                continue;
            }

            ArrayList<String> records = readRecords(file);
            int done = 0;
            if (progress.containsKey(name)) {
                done = progress.get(name);
            }

            for (int r = done; r < records.size(); r++) {
                String record = records.get(r);
                int nextNumber = r + 1;
                int fileIndex = (nextNumber - 1) / 100 + 1;
                String outName = name.replace(".log", "") + "-" + makeNumber(fileIndex) + ".log";
                File outFile = new File(folder, outName);
                FileWriter writer = new FileWriter(outFile, true);
                writer.write(record + "\n");
                writer.close();
                done = nextNumber;
                progress.put(name, done);
                saveProgress(folder, progress);
                System.out.println(name + " -> " + outName + ", record " + done);
            }
        }
    }

    static boolean isSourceFile(String name) {
        if (!name.endsWith(".log")) {
            return false;
        }
        if (name.matches(".*-\\d{4}\\.log")) {
            return false;
        }
        return true;
    }

    static ArrayList<String> readRecords(File file) throws Exception {
        ArrayList<String> records = new ArrayList<String>();
        Scanner sc = new Scanner(file, "UTF-8");
        if (sc.hasNextLine()) {
            sc.nextLine();
        }
        while (sc.hasNextLine()) {
            String line = sc.nextLine();
            if (!line.equals("")) {
                records.add(line);
            }
        }
        sc.close();
        return records;
    }

    static String makeNumber(int n) {
        String number = "" + n;
        while (number.length() < 4) {
            number = "0" + number;
        }
        return number;
    }

    static HashMap<String, Integer> loadProgress(File folder) throws Exception {
        HashMap<String, Integer> progress = new HashMap<String, Integer>();
        File file = new File(folder, "progress.txt");
        if (!file.exists()) {
            return progress;
        }

        Scanner sc = new Scanner(file, "UTF-8");
        while (sc.hasNextLine()) {
            String line = sc.nextLine();
            if (line.equals("")) {
                continue;
            }
            String[] parts = line.split("=");
            if (parts.length == 2) {
                progress.put(parts[0], Integer.parseInt(parts[1]));
            }
        }
        sc.close();
        return progress;
    }

    static void saveProgress(File folder, HashMap<String, Integer> progress) throws Exception {
        File file = new File(folder, "progress.txt");
        FileWriter writer = new FileWriter(file);
        for (String key : progress.keySet()) {
            writer.write(key + "=" + progress.get(key) + "\n");
        }
        writer.close();
    }
}
