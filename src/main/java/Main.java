import java.io.File;
import java.io.FileWriter;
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
            
            // Detect background job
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
                if ((token.equals(">") || token.equals("1>")) && i + 1 < rawParts.size()) {
                    stdoutFile = rawParts.get(++i); stdoutAppend = false;
                } else if ((token.equals(">>") || token.equals("1>>")) && i + 1 < rawParts.size()) {
                    stdoutFile = rawParts.get(++i); stdoutAppend = true;
                } else if (token.equals("2>") && i + 1 < rawParts.size()) {
                    stderrFile = rawParts.get(++i); stderrAppend = false;
                } else if (token.equals("2>>") && i + 1 < rawParts.size()) {
                    stderrFile = rawParts.get(++i); stderrAppend = true;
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
                    try (FileWriter fw = new FileWriter(stdoutFile, stdoutAppend)) { fw.write(output + System.lineSeparator()); }
                } else {
                    System.out.println(output);
                }
                if (stderrFile != null) new FileWriter(stderrFile, stderrAppend).close();
            } else if (command.equals("cd")) {
                if (parts.size() > 1) {
                    String target = parts.get(1);
                    File dir;
                    if (target.equals("~")) dir = new File(System.getenv("HOME"));
                    else if (new File(target).isAbsolute()) dir = new File(target);
                    else dir = new File(currentDirectory, target);

                    if (dir.exists() && dir.isDirectory()) currentDirectory = dir.getCanonicalPath();
                    else {
                        String err = "cd: " + target + ": No such file or directory";
                        if (stderrFile != null) {
                            try (FileWriter fw = new FileWriter(stderrFile, stderrAppend)) { fw.write(err + System.lineSeparator()); }
                        } else {
                            System.out.println(err);
                        }
                    }
                }
            } else if (command.equals("echo")) {
                String output = String.join(" ", parts.subList(1, parts.size()));
                if (stdoutFile != null) {
                    try (FileWriter fw = new FileWriter(stdoutFile, stdoutAppend)) { fw.write(output + System.lineSeparator()); }
                } else {
                    System.out.println(output);
                }
                if (stderrFile != null) new FileWriter(stderrFile, stderrAppend).close();
            } else if (command.equals("type")) {
                if (parts.size() > 1) {
                    String target = parts.get(1);
                    String output;
                    if (builtins.contains(target)) output = target + " is a shell builtin";
                    else {
                        String exe = findExecutable(target);
                        if (exe != null) output = target + " is " + exe;
                        else output = target + ": not found";
                    }
                    if (stdoutFile != null) {
                        try (FileWriter fw = new FileWriter(stdoutFile, stdoutAppend)) { fw.write(output + System.lineSeparator()); }
                    } else {
                        System.out.println(output);
                    }
                    if (stderrFile != null) new FileWriter(stderrFile, stderrAppend).close();
                }
            } else if (command.equals("jobs")) {
                // Placeholder
            } else {
                String executable = findExecutable(command);
                if (executable != null) {
                    ProcessBuilder pb = new ProcessBuilder(parts);
                    pb.directory(new File(currentDirectory));
                    
                    if (stdoutFile != null) {
                        if (stdoutAppend) pb.redirectOutput(ProcessBuilder.Redirect.appendTo(new File(stdoutFile)));
                        else pb.redirectOutput(new File(stdoutFile));
                    } else {
                        pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                    }
                    
                    if (stderrFile != null) {
                        if (stderrAppend) pb.redirectError(ProcessBuilder.Redirect.appendTo(new File(stderrFile)));
                        else pb.redirectError(new File(stderrFile));
                    } else {
                        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                    }
                    
                    Process process = pb.start();
                    if (background) {
                        int jobNumber = ++jobCounter;
                        System.out.println("[" + jobNumber + "] " + process.pid());
                        backgroundJobs.add(new BackgroundJob(jobNumber, process.pid(), String.join(" ", parts), process));
                    } else {
                        process.waitFor();
                    }
                } else {
                    String err = command + ": command not found";
                    if (stderrFile != null) {
                        try (FileWriter fw = new FileWriter(stderrFile, stderrAppend)) { fw.write(err + System.lineSeparator()); }
                    } else {
                        System.out.println(err);
                    }
                }
            }
        }
        scanner.close();
    }
}