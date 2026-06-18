import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
import java.util.Set;

public class Main {

    private static String currentDirectory = System.getProperty("user.dir");
    private static int jobCounter = 0;
    private static final List<BackgroundJob> backgroundJobs = new ArrayList<>();

    private static class BackgroundJob {
        final int number;
        final long pid;
        final String command;
        final Process process;

        BackgroundJob(int number, long pid, String command, Process process) {
            this.number = number;
            this.pid = pid;
            this.command = command;
            this.process = process;
        }
    }

    private static String findExecutable(String command) {
        String path = System.getenv("PATH");
        if (path == null) return null;
        for (String dir : path.split(File.pathSeparator)) {
            File file = new File(dir, command);
            if (file.exists() && file.isFile() && file.canExecute()) return file.getAbsolutePath();
        }
        return null;
    }

    private static void ensureParentDirectoryExists(String filepath) {
        File file = new File(filepath);
        File parent = file.getParentFile();
        if (parent != null) parent.mkdirs();
    }

    private static List<String> parseArguments(String input) {
        List<String> args = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inSingleQuote = false, inDoubleQuote = false;
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (inSingleQuote) {
                if (c == '\'') inSingleQuote = false; else current.append(c);
            } else if (inDoubleQuote) {
                if (c == '"') inDoubleQuote = false;
                else if (c == '\\' && i + 1 < input.length() && (input.charAt(i + 1) == '"' || input.charAt(i + 1) == '\\')) current.append(input.charAt(++i));
                else current.append(c);
            } else if (c == '\\') { if (i + 1 < input.length()) current.append(input.charAt(++i)); }
            else if (c == '\'') inSingleQuote = true;
            else if (c == '"') inDoubleQuote = true;
            else if (Character.isWhitespace(c)) {
                if (current.length() > 0) { args.add(current.toString()); current.setLength(0); }
            } else current.append(c);
        }
        if (current.length() > 0) args.add(current.toString());
        return args;
    }

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);
        Set<String> builtins = Set.of("echo", "exit", "type", "pwd", "cd", "jobs");

        while (true) {
            System.out.print("$ ");
            if (!scanner.hasNextLine()) break;
            String input = scanner.nextLine();
            if (input.isEmpty()) continue;

            List<String> rawParts = parseArguments(input);
            boolean background = false;
            if (!rawParts.isEmpty() && rawParts.get(rawParts.size() - 1).equals("&")) {
                background = true;
                rawParts.remove(rawParts.size() - 1);
            }

            String stdoutFile = null, stderrFile = null;
            boolean stdoutAppend = false, stderrAppend = false;
            List<String> parts = new ArrayList<>();

            for (int i = 0; i < rawParts.size(); i++) {
                String token = rawParts.get(i);
                String op = null, path = null;

                if (token.startsWith(">>") || token.startsWith("1>>")) { op = ">>"; path = token.substring(token.startsWith("1") ? 3 : 2); }
                else if (token.startsWith(">") || token.startsWith("1>")) { op = ">"; path = token.substring(token.startsWith("1") ? 2 : 1); }
                else if (token.startsWith("2>>")) { op = "2>>"; path = token.substring(3); }
                else if (token.startsWith("2>")) { op = "2>"; path = token.substring(2); }

                if (op != null) {
                    if (path.isEmpty() && i + 1 < rawParts.size()) path = rawParts.get(++i);
                    if (op.contains(">")) {
                        if (op.startsWith("2")) { stderrFile = path; stderrAppend = op.contains(">>"); }
                        else { stdoutFile = path; stdoutAppend = op.contains(">>"); }
                    }
                } else {
                    parts.add(token);
                }
            }

            if (parts.isEmpty()) continue;
            String command = parts.get(0);

            if (command.equals("exit")) {
                break;
            } else if (command.equals("pwd")) {
                String output = currentDirectory;
                if (stdoutFile != null) {
                    ensureParentDirectoryExists(stdoutFile);
                    try (FileOutputStream fos = new FileOutputStream(stdoutFile, stdoutAppend)) { fos.write((output + System.lineSeparator()).getBytes()); }
                } else System.out.println(output);
                if (stderrFile != null) { ensureParentDirectoryExists(stderrFile); new FileOutputStream(stderrFile, stderrAppend).close(); }
            } else if (command.equals("cd")) {
                if (parts.size() > 1) {
                    String target = parts.get(1);
                    File dir = target.equals("~") ? new File(System.getenv("HOME")) : (new File(target).isAbsolute() ? new File(target) : new File(currentDirectory, target));
                    if (dir.exists() && dir.isDirectory()) currentDirectory = dir.getCanonicalPath();
                    else {
                        String err = "cd: " + target + ": No such file or directory";
                        if (stderrFile != null) { ensureParentDirectoryExists(stderrFile); try (FileOutputStream fos = new FileOutputStream(stderrFile, stderrAppend)) { fos.write((err + System.lineSeparator()).getBytes()); } }
                        else System.out.println(err);
                    }
                }
            } else if (command.equals("echo")) {
                String output = String.join(" ", parts.subList(1, parts.size()));
                if (stdoutFile != null) {
                    ensureParentDirectoryExists(stdoutFile);
                    try (FileOutputStream fos = new FileOutputStream(stdoutFile, stdoutAppend)) { fos.write((output + System.lineSeparator()).getBytes()); }
                } else System.out.println(output);
                if (stderrFile != null) { ensureParentDirectoryExists(stderrFile); new FileOutputStream(stderrFile, stderrAppend).close(); }
            } else if (command.equals("type")) {
                if (parts.size() > 1) {
                    String target = parts.get(1);
                    String output = builtins.contains(target) ? (target + " is a shell builtin") : (findExecutable(target) != null ? (target + " is " + findExecutable(target)) : (target + ": not found"));
                    if (stdoutFile != null) {
                        ensureParentDirectoryExists(stdoutFile);
                        try (FileOutputStream fos = new FileOutputStream(stdoutFile, stdoutAppend)) { fos.write((output + System.lineSeparator()).getBytes()); }
                    } else System.out.println(output);
                    if (stderrFile != null) { ensureParentDirectoryExists(stderrFile); new FileOutputStream(stderrFile, stderrAppend).close(); }
                }
            } else if (command.equals("jobs")) {
                List<BackgroundJob> finished = new ArrayList<>();
                int size = backgroundJobs.size();
                for (int i = 0; i < size; i++) {
                    BackgroundJob job = backgroundJobs.get(i);
                    String marker = (i == size - 1) ? "+" : ((i == size - 2) ? "-" : " ");
                    if (job.process.isAlive()) {
                        System.out.println("[" + job.number + "]" + marker + "  " + String.format("%-24s", "Running") + job.command + " &");
                    } else {
                        System.out.println("[" + job.number + "]" + marker + "  " + String.format("%-24s", "Done") + job.command);
                        finished.add(job);
                    }
                }
                backgroundJobs.removeAll(finished);
            } else {
                String executable = findExecutable(command);
                if (executable != null) {
                    ProcessBuilder pb = new ProcessBuilder(parts);
                    pb.directory(new File(currentDirectory));
                    if (stdoutFile != null) {
                        ensureParentDirectoryExists(stdoutFile);
                        if (stdoutAppend) pb.redirectOutput(ProcessBuilder.Redirect.appendTo(new File(stdoutFile)));
                        else pb.redirectOutput(new File(stdoutFile));
                    } else pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                    if (stderrFile != null) {
                        ensureParentDirectoryExists(stderrFile);
                        if (stderrAppend) pb.redirectError(ProcessBuilder.Redirect.appendTo(new File(stderrFile)));
                        else pb.redirectError(new File(stderrFile));
                    } else pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                    pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
                    Process process = pb.start();
                    if (background) {
                        int jobNumber = ++jobCounter;
                        System.out.println("[" + jobNumber + "] " + process.pid());
                        backgroundJobs.add(new BackgroundJob(jobNumber, process.pid(), String.join(" ", parts), process));
                    } else process.waitFor();
                } else {
                    String err = command + ": command not found";
                    if (stderrFile != null) {
                        ensureParentDirectoryExists(stderrFile);
                        try (FileOutputStream fos = new FileOutputStream(stderrFile, stderrAppend)) { fos.write((err + System.lineSeparator()).getBytes()); }
                    } else System.out.println(err);
                }
            }
        }
        scanner.close();
    }
}