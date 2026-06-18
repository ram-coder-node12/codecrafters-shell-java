import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
import java.util.Set;

public class Main {

    private static String currentDirectory = System.getProperty("user.dir");

    private static final Set<String> builtins = Set.of(
            "echo",
            "exit",
            "type",
            "pwd",
            "cd",
            "jobs"
    );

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

    private static class ParsedCommand {
        final List<String> args;
        String stdoutFile = null;
        String stderrFile = null;
        boolean stdoutAppend = false;
        boolean stderrAppend = false;

        ParsedCommand(List<String> parts) {
            args = new ArrayList<>();
            for (int i = 0; i < parts.size(); i++) {
                String token = parts.get(i);
                if ((token.equals(">") || token.equals("1>")) && i + 1 < parts.size()) {
                    stdoutFile = parts.get(++i);
                    stdoutAppend = false;
                } else if ((token.equals(">>") || token.equals("1>>")) && i + 1 < parts.size()) {
                    stdoutFile = parts.get(++i);
                    stdoutAppend = true;
                } else if (token.equals("2>") && i + 1 < parts.size()) {
                    stderrFile = parts.get(++i);
                    stderrAppend = false;
                } else if (token.equals("2>>") && i + 1 < parts.size()) {
                    stderrFile = parts.get(++i);
                    stderrAppend = true;
                } else {
                    args.add(token);
                }
            }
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
        File file = new File(filename);
        if (file.getParentFile() != null) {
            file.getParentFile().mkdirs();
        }
        try (FileOutputStream fos =
                     new FileOutputStream(file, append)) {
            fos.write(content.getBytes());
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length >= 1 && args[0].equals("-c")) {
            if (args.length < 2) {
                System.exit(0);
            }
            String command = args[1];
            List<String> cmdArgs = new ArrayList<>();
            for (int i = 1; i < args.length; i++) {
                cmdArgs.add(args[i]);
            }

            if (command.equals("echo")) {
                String output = "";
                if (cmdArgs.size() > 1) {
                    output = String.join(" ", cmdArgs.subList(1, cmdArgs.size()));
                }
                System.out.println(output);
            } else if (command.equals("pwd")) {
                System.out.println(currentDirectory);
            } else if (command.equals("cd")) {
                if (cmdArgs.size() >= 2) {
                    String target = cmdArgs.get(1);
                    File dir;
                    if (target.equals("~")) {
                        dir = new File(System.getenv("HOME"));
                    } else if (new File(target).isAbsolute()) {
                        dir = new File(target);
                    } else {
                        dir = new File(currentDirectory, target);
                    }
                    if (!dir.exists() || !dir.isDirectory()) {
                        System.err.println("cd: " + target + ": No such file or directory");
                    }
                }
            } else if (command.equals("type")) {
                if (cmdArgs.size() >= 2) {
                    String target = cmdArgs.get(1);
                    if (builtins.contains(target)) {
                        System.out.println(target + " is a shell builtin");
                    } else {
                        String executable = findExecutable(target);
                        if (executable != null) {
                            System.out.println(target + " is " + executable);
                        } else {
                            System.out.println(target + ": not found");
                        }
                    }
                }
            }
            System.exit(0);
        }

        Scanner scanner = new Scanner(System.in);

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

            List<List<String>> cmdPartsList = new ArrayList<>();
            List<String> currentCmd = new ArrayList<>();
            for (String part : parts) {
                if (part.equals("|")) {
                    if (!currentCmd.isEmpty()) {
                        cmdPartsList.add(currentCmd);
                        currentCmd = new ArrayList<>();
                    }
                } else {
                    currentCmd.add(part);
                }
            }
            if (!currentCmd.isEmpty()) {
                cmdPartsList.add(currentCmd);
            }

            if (cmdPartsList.isEmpty()) {
                continue;
            }

            if (cmdPartsList.size() > 1) {
                // Pipeline execution
                List<ParsedCommand> pipelineCmds = new ArrayList<>();
                for (List<String> cmdParts : cmdPartsList) {
                    pipelineCmds.add(new ParsedCommand(cmdParts));
                }

                List<ProcessBuilder> builders = new ArrayList<>();
                boolean allFound = true;
                for (ParsedCommand pc : pipelineCmds) {
                    if (pc.args.isEmpty()) {
                        allFound = false;
                        break;
                    }
                    String commandName = pc.args.get(0);
                    if (builtins.contains(commandName)) {
                        String javaExe = System.getProperty("java.home") + File.separator + "bin" + File.separator + "java";
                        String classpath = System.getProperty("java.class.path");
                        List<String> subArgs = new ArrayList<>();
                        subArgs.add(javaExe);
                        subArgs.add("-cp");
                        subArgs.add(classpath);
                        subArgs.add("Main");
                        subArgs.add("-c");
                        subArgs.addAll(pc.args);

                        ProcessBuilder pb = new ProcessBuilder(subArgs);
                        pb.directory(new File(currentDirectory));

                        if (pc.stderrFile != null) {
                            File file = new File(pc.stderrFile);
                            if (file.getParentFile() != null) {
                                file.getParentFile().mkdirs();
                            }
                            if (pc.stderrAppend) {
                                pb.redirectError(ProcessBuilder.Redirect.appendTo(file));
                            } else {
                                pb.redirectError(file);
                            }
                        } else {
                            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                        }

                        builders.add(pb);
                    } else {
                        String executable = findExecutable(commandName);
                        if (executable == null) {
                            System.out.println(commandName + ": command not found");
                            allFound = false;
                            break;
                        }
                        ProcessBuilder pb = new ProcessBuilder(pc.args);
                        pb.directory(new File(currentDirectory));

                        if (pc.stderrFile != null) {
                            File file = new File(pc.stderrFile);
                            if (file.getParentFile() != null) {
                                file.getParentFile().mkdirs();
                            }
                            if (pc.stderrAppend) {
                                pb.redirectError(ProcessBuilder.Redirect.appendTo(file));
                            } else {
                                pb.redirectError(file);
                            }
                        } else {
                            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                        }

                        builders.add(pb);
                    }
                }

                if (allFound && !builders.isEmpty()) {
                    ParsedCommand lastPc = pipelineCmds.get(pipelineCmds.size() - 1);
                    ProcessBuilder lastPb = builders.get(builders.size() - 1);
                    if (lastPc.stdoutFile != null) {
                        File file = new File(lastPc.stdoutFile);
                        if (file.getParentFile() != null) {
                            file.getParentFile().mkdirs();
                        }
                        if (lastPc.stdoutAppend) {
                            lastPb.redirectOutput(ProcessBuilder.Redirect.appendTo(file));
                        } else {
                            lastPb.redirectOutput(file);
                        }
                    } else {
                        lastPb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                    }

                    ProcessBuilder firstPb = builders.get(0);
                    firstPb.redirectInput(ProcessBuilder.Redirect.INHERIT);

                    List<Process> processes = ProcessBuilder.startPipeline(builders);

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
                        Process lastProcess = processes.get(processes.size() - 1);
                        long pid = lastProcess.pid();

                        backgroundJobs.add(
                                new BackgroundJob(
                                        jobNumber,
                                        pid,
                                        String.join(" ", parts),
                                        lastProcess
                                )
                        );
                        System.out.println("[" + jobNumber + "] " + pid);
                    } else {
                        for (Process p : processes) {
                            p.waitFor();
                        }
                    }
                }
            } else {
                // Single command execution
                ParsedCommand pc = new ParsedCommand(cmdPartsList.get(0));
                if (pc.args.isEmpty()) {
                    continue;
                }

                String command = pc.args.get(0);

                if (command.equals("exit")) {
                    break;
                }

                else if (command.equals("echo")) {
                    String output = "";

                    if (pc.args.size() > 1) {
                        output = String.join(" ",
                                pc.args.subList(1, pc.args.size()));
                    }

                    if (pc.stdoutFile != null) {
                        writeToFile(
                                pc.stdoutFile,
                                output + System.lineSeparator(),
                                pc.stdoutAppend
                        );
                    } else {
                        System.out.println(output);
                    }

                    if (pc.stderrFile != null) {
                        writeToFile(pc.stderrFile, "", pc.stderrAppend);
                    }
                }

                else if (command.equals("pwd")) {
                    String output = currentDirectory;

                    if (pc.stdoutFile != null) {
                        writeToFile(
                                pc.stdoutFile,
                                output + System.lineSeparator(),
                                pc.stdoutAppend
                        );
                    } else {
                        System.out.println(output);
                    }

                    if (pc.stderrFile != null) {
                        writeToFile(pc.stderrFile, "", pc.stderrAppend);
                    }
                }

                else if (command.equals("cd")) {
                    if (pc.args.size() < 2) {
                        continue;
                    }

                    String target = pc.args.get(1);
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

                        if (pc.stderrFile != null) {
                            writeToFile(
                                    pc.stderrFile,
                                    error + System.lineSeparator(),
                                    pc.stderrAppend
                            );
                        } else {
                            System.out.println(error);
                        }
                    }
                }

                else if (command.equals("type")) {
                    if (pc.args.size() < 2) {
                        continue;
                    }

                    String target = pc.args.get(1);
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

                    if (pc.stdoutFile != null) {
                        writeToFile(
                                pc.stdoutFile,
                                output + System.lineSeparator(),
                                pc.stdoutAppend
                        );
                    } else {
                        System.out.println(output);
                    }

                    if (pc.stderrFile != null) {
                        writeToFile(pc.stderrFile, "", pc.stderrAppend);
                    }
                }

                else if (command.equals("jobs")) {
                    reapBackgroundJobs(true);
                }

                else {
                    String executable = findExecutable(command);

                    if (executable != null) {
                        ProcessBuilder pb = new ProcessBuilder(pc.args);
                        pb.directory(new File(currentDirectory));

                        if (pc.stdoutFile != null) {
                            File file = new File(pc.stdoutFile);
                            if (file.getParentFile() != null) {
                                file.getParentFile().mkdirs();
                            }
                            if (pc.stdoutAppend) {
                                pb.redirectOutput(
                                        ProcessBuilder.Redirect.appendTo(file)
                                );
                            } else {
                                pb.redirectOutput(file);
                            }
                        } else {
                            pb.redirectOutput(
                                    ProcessBuilder.Redirect.INHERIT
                            );
                        }

                        if (pc.stderrFile != null) {
                            File file = new File(pc.stderrFile);
                            if (file.getParentFile() != null) {
                                file.getParentFile().mkdirs();
                            }
                            if (pc.stderrAppend) {
                                pb.redirectError(
                                        ProcessBuilder.Redirect.appendTo(file)
                                );
                            } else {
                                pb.redirectError(file);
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
        }

        scanner.close();
    }
}