import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);
        String currentDir = System.getProperty("user.dir");
        
        while (true) {
            System.out.print("$ ");
            String input = scanner.nextLine();
            
            List<String> parsedArgs = parseInput(input);
            if (parsedArgs.isEmpty()) continue;
            
            String cmd = parsedArgs.get(0);
            
            if (cmd.equals("exit")) {
                int status = 0;
                if (parsedArgs.size() > 1) {
                    try {
                        status = Integer.parseInt(parsedArgs.get(1));
                    } catch (NumberFormatException e) {
                        // do nothing
                    }
                }
                System.exit(status);
            } else if (cmd.equals("pwd")) {
                System.out.println(currentDir);
            } else if (cmd.equals("cd")) {
                String target = parsedArgs.size() > 1 ? parsedArgs.get(1) : "~";
                if (target.startsWith("~")) {
                    String home = System.getenv("HOME");
                    if (home == null) home = System.getProperty("user.home");
                    target = target.replaceFirst("~", home);
                }
                Path targetPath = Paths.get(target);
                if (!targetPath.isAbsolute()) {
                    targetPath = Paths.get(currentDir, target);
                }
                targetPath = targetPath.normalize();
                File targetFile = targetPath.toFile();
                if (targetFile.exists() && targetFile.isDirectory()) {
                    currentDir = targetPath.toString();
                } else {
                    System.out.println("cd: " + (parsedArgs.size() > 1 ? parsedArgs.get(1) : "~") + ": No such file or directory");
                }
            } else if (cmd.equals("echo")) {
                for (int i = 1; i < parsedArgs.size(); i++) {
                    System.out.print(parsedArgs.get(i));
                    if (i < parsedArgs.size() - 1) {
                        System.out.print(" ");
                    }
                }
                System.out.println();
            } else if (cmd.equals("type")) {
                if (parsedArgs.size() > 1) {
                    String typeCmd = parsedArgs.get(1);
                    if (typeCmd.equals("echo") || typeCmd.equals("exit") || typeCmd.equals("type") || typeCmd.equals("pwd") || typeCmd.equals("cd")) {
                        System.out.println(typeCmd + " is a shell builtin");
                    } else {
                        String path = getPath(typeCmd);
                        if (path != null) {
                            System.out.println(typeCmd + " is " + path);
                        } else {
                            System.out.println(typeCmd + ": not found");
                        }
                    }
                }
            } else {
                String path = getPath(cmd);
                if (path != null) {
                    try {
                        ProcessBuilder pb = new ProcessBuilder(parsedArgs);
                        pb.directory(new File(currentDir));
                        pb.inheritIO();
                        Process process = pb.start();
                        process.waitFor();
                    } catch (IOException | InterruptedException e) {
                        System.out.println(e.getMessage());
                    }
                } else {
                    System.out.println(input + ": command not found");
                }
            }
        }
    }

    private static String getPath(String cmd) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv != null) {
            String[] paths = pathEnv.split(File.pathSeparator);
            for (String p : paths) {
                File file = new File(p, cmd);
                if (file.exists() && file.isFile() && file.canExecute()) {
                    return file.getAbsolutePath();
                }
            }
        }
        return null;
    }

    private static List<String> parseInput(String input) {
        List<String> args = new ArrayList<>();
        StringBuilder currentArg = new StringBuilder();
        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;
        boolean escaped = false;
        boolean inArg = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (escaped) {
                currentArg.append(c);
                escaped = false;
                inArg = true;
                continue;
            }

            if (c == '\\') {
                if (inSingleQuotes) {
                    currentArg.append(c);
                    inArg = true;
                } else if (inDoubleQuotes) {
                    if (i + 1 < input.length()) {
                        char next = input.charAt(i + 1);
                        if (next == '"' || next == '\\' || next == '$' || next == '`') {
                            escaped = true;
                            inArg = true;
                        } else {
                            currentArg.append(c);
                            inArg = true;
                        }
                    } else {
                        currentArg.append(c);
                        inArg = true;
                    }
                } else {
                    escaped = true;
                    inArg = true;
                }
            } else if (c == '\'') {
                if (inDoubleQuotes) {
                    currentArg.append(c);
                } else {
                    inSingleQuotes = !inSingleQuotes;
                }
                inArg = true;
            } else if (c == '"') {
                if (inSingleQuotes) {
                    currentArg.append(c);
                } else {
                    inDoubleQuotes = !inDoubleQuotes;
                }
                inArg = true;
            } else if (c == ' ' || c == '\t') {
                if (inSingleQuotes || inDoubleQuotes) {
                    currentArg.append(c);
                    inArg = true;
                } else {
                    if (inArg) {
                        args.add(currentArg.toString());
                        currentArg.setLength(0);
                        inArg = false;
                    }
                }
            } else {
                currentArg.append(c);
                inArg = true;
            }
        }
        
        if (inArg) {
            args.add(currentArg.toString());
        }
        
        return args;
    }
}
