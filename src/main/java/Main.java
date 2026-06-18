import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
import java.util.Set;

public class Main {

    private static String currentDirectory = System.getProperty("user.dir");

    // Tracks background jobs so the "jobs" builtin can list them later.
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

    private static final List<BackgroundJob> backgroundJobs = new ArrayList<>();

    private static void reapBackgroundJobs(boolean showAll) {
        if (backgroundJobs.isEmpty()) {
            return;
        }
        try {
            Thread.sleep(10);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        List<BackgroundJob> toRemove = new ArrayList<>();
        int size = backgroundJobs.size();
        for (int i = 0; i < size; i++) {
            BackgroundJob job = backgroundJobs.get(i);
            String symbol = " ";
            if (i == size - 1) {
                symbol = "+";
            } else if (i == size - 2) {
                symbol = "-";
            }
            if (job.process.isAlive()) {
                if (showAll) {
                    System.out.println(
                            "[" + job.number + "]" + symbol + "  Running                 " + job.command + " &"
                    );
                }
            } else {
                System.out.println(
                        "[" + job.number + "]" + symbol + "  Done                 " + job.command
                );
                toRemove.add(job);
            }
        }
        backgroundJobs.removeAll(toRemove);
    }

    private static String findExecutable(String command) {
        String path = System.getenv("PATH");

        if (path == null) {
            return null;
        }

        for (String dir : path.split(File.pathSeparator)) {
            File file = new File(dir, command);

            if (file.exists() && file.isFile() && file.canExecute()) {
                return file.getAbsolutePath();
            }
        }

        return null;
    }

    private static List<String> parseArguments(String input) {
        List<String> args = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (inSingleQuote) {
                if (c == '\'') {
                    inSingleQuote = false;
                } else {
                    current.append(c);
                }
                continue;
            }

            if (inDoubleQuote) {
                if (c == '"') {
                    inDoubleQuote = false;
                    continue;
                }

                if (c == '\\' && i + 1 < input.length()) {
                    char next = input.charAt(i + 1);

                    if (next == '"' || next == '\\') {
                        current.append(next);
                        i++;
                        continue;
                    }
                }

                current.append(c);
                continue;
            }

            if (c == '\\') {
                if (i + 1 < input.length()) {
                    current.append(input.charAt(i + 1));
                    i++;
                }
                continue;
            }

            if (c == '\'') {
                inSingleQuote = true;
                continue;
            }

            if (c == '"') {
                inDoubleQuote = true;
                continue;
            }

            if (Character.isWhitespace(c)) {
                if (current.length() > 0) {
                    args.add(current.toString());
                    current.setLength(0);
                }
            } else {
                current.append(c);
            }
        }

        if (current.length() > 0) {
            args.add(current.toString());
        }

        return args;
    }

    private static void writeToFile(
            String filename,
            String content,
            boolean append
    ) throws Exception {
        try (FileOutputStream fos =
                     new FileOutputStream(filename, append)) {
            fos.write(content.getBytes());
        }
    }

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        Set<String> builtins = Set.of(
                "echo",
                "exit",
                "type",
                "pwd",
                "cd",
                "jobs"
        );

        while (true) {
            reapBackgroundJobs(false);
            System.out.print("$ ");

            if (!scanner.hasNextLine()) {
                break;
            }

            String input = scanner.nextLine();

            if (input.isEmpty()) {
                continue;
            }

            List<String> parts = parseArguments(input);

            if (parts.isEmpty()) {
                continue;
            }

            String stdoutFile = null;
            String stderrFile = null;

            boolean stdoutAppend = false;
            boolean stderrAppend = false;

            List<String> cleaned = new ArrayList<>();

            for (int i = 0; i < parts.size(); i++) {
                String token = parts.get(i);

                if ((token.equals(">") || token.equals("1>"))
                        && i + 1 < parts.size()) {

                    stdoutFile = parts.get(++i);
                    stdoutAppend = false;
                }

                else if ((token.equals(">>") || token.equals("1>>"))
                        && i + 1 < parts.size()) {

                    stdoutFile = parts.get(++i);
                    stdoutAppend = true;
                }

                else if (token.equals("2>")
                        && i + 1 < parts.size()) {

                    stderrFile = parts.get(++i);
                    stderrAppend = false;
                }

                else if (token.equals("2>>")
                        && i + 1 < parts.size()) {

                    stderrFile = parts.get(++i);
                    stderrAppend = true;
                }

                else {
                    cleaned.add(token);
                }
            }

            parts = cleaned;

            // Detect a trailing "&" token, which means "run this in the background".
            boolean background = false;

            if (!parts.isEmpty()
                    && parts.get(parts.size() - 1).equals("&")) {
                background = true;
                parts.remove(parts.size() - 1);
            }

            if (parts.isEmpty()) {
                continue;
            }

            String command = parts.get(0);

            if (command.equals("exit")) {
                break;
            }

            else if (command.equals("echo")) {
                String output = "";

                if (parts.size() > 1) {
                    output = String.join(" ",
                            parts.subList(1, parts.size()));
                }

                if (stdoutFile != null) {
                    writeToFile(
                            stdoutFile,
                            output + System.lineSeparator(),
                            stdoutAppend
                    );
                } else {
                    System.out.println(output);
                }

                if (stderrFile != null) {
                    writeToFile(stderrFile, "", stderrAppend);
                }
            }

            else if (command.equals("pwd")) {
                String output = currentDirectory;

                if (stdoutFile != null) {
                    writeToFile(
                            stdoutFile,
                            output + System.lineSeparator(),
                            stdoutAppend
                    );
                } else {
                    System.out.println(output);
                }

                if (stderrFile != null) {
                    writeToFile(stderrFile, "", stderrAppend);
                }
            }

            else if (command.equals("cd")) {
                if (parts.size() < 2) {
                    continue;
                }

                String target = parts.get(1);
                File dir;

                if (target.equals("~")) {
                    dir = new File(System.getenv("HOME"));
                } else if (new File(target).isAbsolute()) {
                    dir = new File(target);
                } else {
                    dir = new File(currentDirectory, target);
                }

                if (dir.exists() && dir.isDirectory()) {
                    currentDirectory = dir.getCanonicalPath();
                } else {
                    String error =
                            "cd: " + target +
                            ": No such file or directory";

                    if (stderrFile != null) {
                        writeToFile(
                                stderrFile,
                                error + System.lineSeparator(),
                                stderrAppend
                        );
                    } else {
                        System.out.println(error);
                    }
                }
            }

            else if (command.equals("type")) {
                if (parts.size() < 2) {
                    continue;
                }

                String target = parts.get(1);
                String output;

                if (builtins.contains(target)) {
                    output = target + " is a shell builtin";
                } else {
                    String executable = findExecutable(target);

                    if (executable != null) {
                        output = target + " is " + executable;
                    } else {
                        output = target + ": not found";
                    }
                }

                if (stdoutFile != null) {
                    writeToFile(
                            stdoutFile,
                            output + System.lineSeparator(),
                            stdoutAppend
                    );
                } else {
                    System.out.println(output);
                }

                if (stderrFile != null) {
                    writeToFile(stderrFile, "", stderrAppend);
                }
            }

            else if (command.equals("jobs")) {
                reapBackgroundJobs(true);
            }

            else {
                String executable = findExecutable(command);

                if (executable != null) {
                    ProcessBuilder pb = new ProcessBuilder(parts);
                    pb.directory(new File(currentDirectory));

                    if (stdoutFile != null) {
                        if (stdoutAppend) {
                            pb.redirectOutput(
                                    ProcessBuilder.Redirect.appendTo(
                                            new File(stdoutFile)
                                    )
                            );
                        } else {
                            pb.redirectOutput(new File(stdoutFile));
                        }
                    } else {
                        pb.redirectOutput(
                                ProcessBuilder.Redirect.INHERIT
                        );
                    }

                    if (stderrFile != null) {
                        if (stderrAppend) {
                            pb.redirectError(
                                    ProcessBuilder.Redirect.appendTo(
                                            new File(stderrFile)
                                    )
                            );
                        } else {
                            pb.redirectError(new File(stderrFile));
                        }
                    } else {
                        pb.redirectError(
                                ProcessBuilder.Redirect.INHERIT
                        );
                    }

                    Process process = pb.start();

                    if (background) {
                        int jobNumber = 1;
                        while (true) {
                            boolean found = false;
                            for (BackgroundJob job : backgroundJobs) {
                                if (job.number == jobNumber) {
                                    found = true;
                                    break;
                                }
                            }
                            if (!found) {
                                break;
                            }
                            jobNumber++;
                        }
                        long pid = process.pid();

                        backgroundJobs.add(
                                new BackgroundJob(
                                        jobNumber,
                                        pid,
                                        String.join(" ", parts),
                                        process
                                )
                        );

                        System.out.println(
                                "[" + jobNumber + "] " + pid
                        );
                    } else {
                        process.waitFor();
                    }
                } else {
                    System.out.println(
                            command + ": command not found"
                    );
                }
            }
        }

        scanner.close();
    }
}