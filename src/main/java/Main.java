import java.io.File;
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

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        Set<String> builtins = Set.of("echo", "exit", "type", "pwd", "cd");

        File currentDirectory = new File(System.getProperty("user.dir")).getCanonicalFile();

        while (true) {
            System.out.print("$ ");

            String input = scanner.nextLine();

            if (input.isEmpty()) {
                continue;
            }

            String[] parts = input.split(" ");
            String command = parts[0];

            if (command.equals("exit")) {
                break;
            } else if (command.equals("echo")) {
                if (input.length() > 5) {
                    System.out.println(input.substring(5));
                } else {
                    System.out.println();
                }
            } else if (command.equals("pwd")) {
                System.out.println(currentDirectory.getAbsolutePath());
            } else if (command.equals("cd")) {
                if (parts.length < 2) {
                    continue;
                }

                String path = parts[1];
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
                    System.out.println("cd: " + path + ": No such file or directory");
                }
            } else if (command.equals("type")) {
                if (parts.length < 2) {
                    continue;
                }

                String target = parts[1];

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
            } else {
                String executable = findExecutable(command);

                if (executable == null) {
                    System.out.println(command + ": command not found");
                    continue;
                }

                Process process = new ProcessBuilder(parts)
                        .directory(currentDirectory)
                        .inheritIO()
                        .start();

                process.waitFor();
            }
        }

        scanner.close();
    }
}