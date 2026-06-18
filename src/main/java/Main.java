import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
import java.util.Set;

public class Main {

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

    private static List<String> parseCommand(String input) {
        List<String> args = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;

        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);

            if (ch == '\\' && !inSingleQuote && !inDoubleQuote) {
                if (i + 1 < input.length()) {
                    current.append(input.charAt(i + 1));
                    i++;
                }
                continue;
            }

            if (ch == '\\' && inDoubleQuote) {
                if (i + 1 < input.length()) {
                    char next = input.charAt(i + 1);

                    if (next == '\\' || next == '"' || next == '$' || next == '`') {
                        current.append(next);
                        i++;
                        continue;
                    }
                }

                current.append(ch);
                continue;
            }

            if (ch == '\'' && !inDoubleQuote) {
                inSingleQuote = !inSingleQuote;
                continue;
            }

            if (ch == '"' && !inSingleQuote) {
                inDoubleQuote = !inDoubleQuote;
                continue;
            }

            if (Character.isWhitespace(ch)
                    && !inSingleQuote
                    && !inDoubleQuote) {

                if (current.length() > 0) {
                    args.add(current.toString());
                    current.setLength(0);
                }
            } else {
                current.append(ch);
            }
        }

        if (current.length() > 0) {
            args.add(current.toString());
        }

        return args;
    }

    private static File resolveFile(String path, File currentDirectory) {
        File f = new File(path);

        if (!f.isAbsolute()) {
            f = new File(currentDirectory, path);
        }

        return f;
    }

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        Set<String> builtins = Set.of(
                "echo",
                "exit",
                "type",
                "pwd",
                "cd"
        );

        File currentDirectory =
                new File(System.getProperty("user.dir")).getCanonicalFile();

        while (true) {
            System.out.print("$ ");

            String input = scanner.nextLine();

            if (input.isEmpty()) {
                continue;
            }

            List<String> parts = parseCommand(input);

            if (parts.isEmpty()) {
                continue;
            }

            String errorFile = null;
            String outputFile = null;
            boolean appendError = false;
            boolean appendOutput = false;

            // Scan for redirection operators:
            //   "2>"  / "2>>" for stderr (truncate / append)
            //   ">" or "1>" / ">>" or "1>>" for stdout (truncate / append)
            // and strip them (plus their filename argument) out of the command's args.
            for (int i = 0; i < parts.size(); i++) {
                String token = parts.get(i);

                if (token.equals("2>>")) {
                    if (i + 1 < parts.size()) {
                        errorFile = parts.get(i + 1);
                        appendError = true;

                        parts.remove(i + 1);
                        parts.remove(i);
                        i--;
                    }
                } else if (token.equals("2>")) {
                    if (i + 1 < parts.size()) {
                        errorFile = parts.get(i + 1);
                        appendError = false;

                        parts.remove(i + 1);
                        parts.remove(i);
                        i--;
                    }
                } else if (token.equals(">>") || token.equals("1>>")) {
                    if (i + 1 < parts.size()) {
                        outputFile = parts.get(i + 1);
                        appendOutput = true;

                        parts.remove(i + 1);
                        parts.remove(i);
                        i--;
                    }
                } else if (token.equals(">") || token.equals("1>")) {
                    if (i + 1 < parts.size()) {
                        outputFile = parts.get(i + 1);
                        appendOutput = false;

                        parts.remove(i + 1);
                        parts.remove(i);
                        i--;
                    }
                }
            }

            if (parts.isEmpty()) {
                continue;
            }

            String command = parts.get(0);

            // Ensure parent directories exist and the target files are created,
            // matching the expected behavior even if nothing is ever written to them.
            File errFileHandle = null;
            File outFileHandle = null;

            if (errorFile != null) {
                errFileHandle = resolveFile(errorFile, currentDirectory);
                if (errFileHandle.getParentFile() != null) {
                    errFileHandle.getParentFile().mkdirs();
                }
                errFileHandle.createNewFile();
            }

            if (outputFile != null) {
                outFileHandle = resolveFile(outputFile, currentDirectory);
                if (outFileHandle.getParentFile() != null) {
                    outFileHandle.getParentFile().mkdirs();
                }
                outFileHandle.createNewFile();
            }

            if (command.equals("exit")) {
                break;
            }

            else if (command.equals("echo")) {

                PrintStream out = System.out;

                if (outFileHandle != null) {
                    out = new PrintStream(new FileOutputStream(outFileHandle, appendOutput));
                }

                StringBuilder sb = new StringBuilder();
                for (int i = 1; i < parts.size(); i++) {
                    if (i > 1) {
                        sb.append(" ");
                    }
                    sb.append(parts.get(i));
                }

                out.println(sb.toString());

                if (outFileHandle != null) {
                    out.close();
                }
            }

            else if (command.equals("pwd")) {

                PrintStream out = System.out;

                if (outFileHandle != null) {
                    out = new PrintStream(new FileOutputStream(outFileHandle, appendOutput));
                }

                out.println(currentDirectory.getAbsolutePath());

                if (outFileHandle != null) {
                    out.close();
                }
            }

            else if (command.equals("cd")) {

                if (parts.size() < 2) {
                    continue;
                }

                String path = parts.get(1);
                File targetDir;

                if (path.equals("~")) {
                    targetDir = new File(System.getenv("HOME"));
                } else if (new File(path).isAbsolute()) {
                    targetDir = new File(path);
                } else {
                    targetDir = new File(currentDirectory, path);
                }

                targetDir = targetDir.getCanonicalFile();

                if (targetDir.exists() && targetDir.isDirectory()) {
                    currentDirectory = targetDir;
                } else {

                    String msg =
                            "cd: " + path + ": No such file or directory";

                    if (errFileHandle == null) {
                        System.err.println(msg);
                    } else {
                        java.nio.file.StandardOpenOption writeOption = appendError
                                ? java.nio.file.StandardOpenOption.APPEND
                                : java.nio.file.StandardOpenOption.TRUNCATE_EXISTING;

                        java.nio.file.Files.writeString(
                                errFileHandle.toPath(),
                                msg + System.lineSeparator(),
                                java.nio.file.StandardOpenOption.CREATE,
                                writeOption
                        );
                    }
                }
            }

            else if (command.equals("type")) {

                if (parts.size() < 2) {
                    continue;
                }

                PrintStream out = System.out;

                if (outFileHandle != null) {
                    out = new PrintStream(new FileOutputStream(outFileHandle, appendOutput));
                }

                String target = parts.get(1);

                if (builtins.contains(target)) {
                    out.println(target + " is a shell builtin");
                } else {
                    String executable = findExecutable(target);

                    if (executable != null) {
                        out.println(target + " is " + executable);
                    } else {
                        out.println(target + ": not found");
                    }
                }

                if (outFileHandle != null) {
                    out.close();
                }
            }

            else {
                String executable = findExecutable(command);

                if (executable == null) {
                    System.out.println(command + ": command not found");
                    continue;
                }

                ProcessBuilder pb = new ProcessBuilder(parts);
                pb.directory(currentDirectory);

                pb.redirectInput(ProcessBuilder.Redirect.INHERIT);

                if (outFileHandle != null) {
                    if (appendOutput) {
                        pb.redirectOutput(ProcessBuilder.Redirect.appendTo(outFileHandle));
                    } else {
                        pb.redirectOutput(outFileHandle);
                    }
                } else {
                    pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                }

                if (errFileHandle != null) {
                    if (appendError) {
                        pb.redirectError(ProcessBuilder.Redirect.appendTo(errFileHandle));
                    } else {
                        pb.redirectError(errFileHandle);
                    }
                } else {
                    pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                }

                Process process = pb.start();
                process.waitFor();
            }
        }

        scanner.close();
    }
}