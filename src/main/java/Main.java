import java.io.File;
import java.io.IOException;
import java.io.PrintStream;
import java.io.FileOutputStream;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class Main {
    static class Job {
        int id;
        Process process;
        String cmdLine;
    }
    static List<Job> backgroundJobs = new ArrayList<>();

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);
        String currentDir = System.getProperty("user.dir");
        
        while (true) {
            List<Job> toRemove = new ArrayList<>();
            int size = backgroundJobs.size();
            for (int i = 0; i < size; i++) {
                Job job = backgroundJobs.get(i);
                if (!job.process.isAlive()) {
                    String displayCmd = job.cmdLine;
                    if (displayCmd.endsWith(" &")) {
                        displayCmd = displayCmd.substring(0, displayCmd.length() - 2);
                    } else if (displayCmd.endsWith("&")) {
                        displayCmd = displayCmd.substring(0, displayCmd.length() - 1);
                    }
                    char sign = ' ';
                    if (i == size - 1) sign = '+';
                    else if (i == size - 2) sign = '-';
                    
                    System.out.printf("[%d]%c  Done                 %s\n", job.id, sign, displayCmd);
                    toRemove.add(job);
                }
            }
            backgroundJobs.removeAll(toRemove);

            System.out.print("$ ");
            String input = scanner.nextLine();
            
            List<String> parsedArgs = parseInput(input);
            if (parsedArgs.isEmpty()) continue;
            
            boolean runInBackground = false;
            if (parsedArgs.get(parsedArgs.size() - 1).equals("&")) {
                runInBackground = true;
                parsedArgs.remove(parsedArgs.size() - 1);
                if (parsedArgs.isEmpty()) continue;
            }

            String redirectOut = null;
            boolean appendOut = false;
            String redirectErr = null;
            boolean appendErr = false;

            for (int i = 0; i < parsedArgs.size() - 1; i++) {
                String arg = parsedArgs.get(i);
                if (arg.equals(">") || arg.equals("1>")) {
                    redirectOut = parsedArgs.get(i + 1);
                    appendOut = false;
                    parsedArgs.remove(i);
                    parsedArgs.remove(i);
                    i--;
                } else if (arg.equals(">>") || arg.equals("1>>")) {
                    redirectOut = parsedArgs.get(i + 1);
                    appendOut = true;
                    parsedArgs.remove(i);
                    parsedArgs.remove(i);
                    i--;
                } else if (arg.equals("2>")) {
                    redirectErr = parsedArgs.get(i + 1);
                    appendErr = false;
                    parsedArgs.remove(i);
                    parsedArgs.remove(i);
                    i--;
                } else if (arg.equals("2>>")) {
                    redirectErr = parsedArgs.get(i + 1);
                    appendErr = true;
                    parsedArgs.remove(i);
                    parsedArgs.remove(i);
                    i--;
                }
            }

            if (parsedArgs.isEmpty()) continue;

            PrintStream out = System.out;
            PrintStream err = System.err;
            boolean customOut = false;
            boolean customErr = false;

            try {
                File outFile = null;
                File errFile = null;

                if (redirectOut != null) {
                    Path p = Paths.get(redirectOut);
                    if (!p.isAbsolute()) p = Paths.get(currentDir, redirectOut);
                    outFile = p.normalize().toFile();
                    try {
                        out = new PrintStream(new FileOutputStream(outFile, appendOut));
                        customOut = true;
                    } catch (IOException e) {
                        System.err.println("bash: " + redirectOut + ": No such file or directory");
                        continue;
                    }
                }
                if (redirectErr != null) {
                    Path p = Paths.get(redirectErr);
                    if (!p.isAbsolute()) p = Paths.get(currentDir, redirectErr);
                    errFile = p.normalize().toFile();
                    try {
                        err = new PrintStream(new FileOutputStream(errFile, appendErr));
                        customErr = true;
                    } catch (IOException e) {
                        System.err.println("bash: " + redirectErr + ": No such file or directory");
                        if (customOut) out.close();
                        continue;
                    }
                }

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
                    out.println(currentDir);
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
                        err.println("cd: " + (parsedArgs.size() > 1 ? parsedArgs.get(1) : "~") + ": No such file or directory");
                    }
                } else if (cmd.equals("echo")) {
                    for (int i = 1; i < parsedArgs.size(); i++) {
                        out.print(parsedArgs.get(i));
                        if (i < parsedArgs.size() - 1) {
                            out.print(" ");
                        }
                    }
                    out.println();
                } else if (cmd.equals("jobs")) {
                    List<Job> jobsToRemove = new ArrayList<>();
                    int jobsSize = backgroundJobs.size();
                    for (int i = 0; i < jobsSize; i++) {
                        Job job = backgroundJobs.get(i);
                        String status;
                        String displayCmd = job.cmdLine;
                        if (job.process.isAlive()) {
                            status = "Running";
                        } else {
                            status = "Done";
                            jobsToRemove.add(job);
                            if (displayCmd.endsWith(" &")) {
                                displayCmd = displayCmd.substring(0, displayCmd.length() - 2);
                            } else if (displayCmd.endsWith("&")) {
                                displayCmd = displayCmd.substring(0, displayCmd.length() - 1);
                            }
                        }
                        char sign = ' ';
                        if (i == jobsSize - 1) sign = '+';
                        else if (i == jobsSize - 2) sign = '-';
                        
                        out.printf("[%d]%c  %s                 %s\n", job.id, sign, status, displayCmd);
                    }
                    backgroundJobs.removeAll(jobsToRemove);
                } else if (cmd.equals("type")) {
                    if (parsedArgs.size() > 1) {
                        String typeCmd = parsedArgs.get(1);
                        if (typeCmd.equals("echo") || typeCmd.equals("exit") || typeCmd.equals("type") || typeCmd.equals("pwd") || typeCmd.equals("cd") || typeCmd.equals("jobs")) {
                            out.println(typeCmd + " is a shell builtin");
                        } else {
                            String path = getPath(typeCmd);
                            if (path != null) {
                                out.println(typeCmd + " is " + path);
                            } else {
                                out.println(typeCmd + ": not found");
                            }
                        }
                    }
                } else {
                    String path = getPath(cmd);
                    if (path != null) {
                        try {
                            ProcessBuilder pb = new ProcessBuilder(parsedArgs);
                            pb.directory(new File(currentDir));
                            if (redirectOut != null) {
                                pb.redirectOutput(appendOut ? ProcessBuilder.Redirect.appendTo(outFile) : ProcessBuilder.Redirect.to(outFile));
                            } else {
                                pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                            }
                            if (redirectErr != null) {
                                pb.redirectError(appendErr ? ProcessBuilder.Redirect.appendTo(errFile) : ProcessBuilder.Redirect.to(errFile));
                            } else {
                                pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                            }
                            Process process = pb.start();
                            if (runInBackground) {
                                Job job = new Job();
                                int newId = 1;
                                while (true) {
                                    boolean used = false;
                                    for (Job j : backgroundJobs) {
                                        if (j.id == newId) {
                                            used = true;
                                            break;
                                        }
                                    }
                                    if (!used) break;
                                    newId++;
                                }
                                job.id = newId;
                                job.process = process;
                                job.cmdLine = input.trim();
                                backgroundJobs.add(job);
                                System.out.println("[" + job.id + "] " + process.pid());
                            } else {
                                process.waitFor();
                            }
                        } catch (IOException | InterruptedException e) {
                            err.println(e.getMessage());
                        }
                    } else {
                        out.println(input + ": command not found");
                    }
                }
            } finally {
                if (customOut) out.close();
                if (customErr) err.close();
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
            } else if (c == '>' && !inSingleQuotes && !inDoubleQuotes) {
                boolean isAppend = (i + 1 < input.length() && input.charAt(i + 1) == '>');
                String op = isAppend ? ">>" : ">";
                
                if (currentArg.toString().equals("1") || currentArg.toString().equals("2")) {
                    currentArg.append(op);
                    args.add(currentArg.toString());
                    currentArg.setLength(0);
                    inArg = false;
                } else {
                    if (inArg) {
                        args.add(currentArg.toString());
                        currentArg.setLength(0);
                    }
                    args.add(op);
                    inArg = false;
                }
                if (isAppend) {
                    i++;
                }
            } else if (c == '&' && !inSingleQuotes && !inDoubleQuotes) {
                if (inArg) {
                    args.add(currentArg.toString());
                    currentArg.setLength(0);
                }
                args.add("&");
                inArg = false;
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
