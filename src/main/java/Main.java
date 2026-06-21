import java.io.File;
import java.io.IOException;
import java.io.PrintStream;
import java.io.FileOutputStream;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
import java.util.concurrent.TimeUnit;

public class Main {
    static class Job {
        int id;
        Process process;
        String cmdLine;
    }
    static List<Job> backgroundJobs = new ArrayList<>();
    static String currentDir;

    static class Redirects {
        String out; boolean appendOut;
        String err; boolean appendErr;
    }

    private static Redirects extractRedirects(List<String> args) {
        Redirects r = new Redirects();
        for (int i = 0; i < args.size() - 1; i++) {
            String arg = args.get(i);
            if (arg.equals(">") || arg.equals("1>")) {
                r.out = args.get(i + 1);
                r.appendOut = false;
                args.remove(i); args.remove(i); i--;
            } else if (arg.equals(">>") || arg.equals("1>>")) {
                r.out = args.get(i + 1);
                r.appendOut = true;
                args.remove(i); args.remove(i); i--;
            } else if (arg.equals("2>")) {
                r.err = args.get(i + 1);
                r.appendErr = false;
                args.remove(i); args.remove(i); i--;
            } else if (arg.equals("2>>")) {
                r.err = args.get(i + 1);
                r.appendErr = true;
                args.remove(i); args.remove(i); i--;
            }
        }
        return r;
    }

    private static boolean isBuiltin(String cmd) {
        return cmd.equals("exit") || cmd.equals("pwd") || cmd.equals("cd") || cmd.equals("echo") || cmd.equals("type") || cmd.equals("jobs");
    }

    private static void executeBuiltin(String cmd, List<String> parsedArgs, PrintStream out, PrintStream err) {
        if (cmd.equals("exit")) {
            int status = 0;
            if (parsedArgs.size() > 1) {
                try {
                    status = Integer.parseInt(parsedArgs.get(1));
                } catch (NumberFormatException e) {}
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
                // Give recently-terminated processes a moment to be reaped
                if (job.process.isAlive()) {
                    try { job.process.waitFor(100, TimeUnit.MILLISECONDS); } catch (InterruptedException e) {}
                }
                String status;
                String displayCmd = job.cmdLine;
                // Always strip trailing & from the displayed command line
                if (displayCmd.endsWith(" &")) {
                    displayCmd = displayCmd.substring(0, displayCmd.length() - 2);
                } else if (displayCmd.endsWith("&")) {
                    displayCmd = displayCmd.substring(0, displayCmd.length() - 1);
                }
                if (job.process.isAlive()) {
                    status = "Running";
                } else {
                    status = "Done";
                    jobsToRemove.add(job);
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
                if (isBuiltin(typeCmd)) {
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
        }
    }

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);
        currentDir = System.getProperty("user.dir");
        
        while (true) {
            List<Job> reapedJobs = new ArrayList<>();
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
                    reapedJobs.add(job);
                }
            }
            backgroundJobs.removeAll(reapedJobs);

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

            List<List<String>> pipelineCommands = new ArrayList<>();
            List<String> currentCommandArgs = new ArrayList<>();
            for (String arg : parsedArgs) {
                if (arg.equals("|")) {
                    pipelineCommands.add(currentCommandArgs);
                    currentCommandArgs = new ArrayList<>();
                } else {
                    currentCommandArgs.add(arg);
                }
            }
            pipelineCommands.add(currentCommandArgs);

            File prevInputFile = null;
            List<Process> allExternalProcesses = new ArrayList<>();

            int i = 0;
            while (i < pipelineCommands.size()) {
                List<String> cmdArgs = pipelineCommands.get(i);
                if (cmdArgs.isEmpty()) { i++; continue; }
                String cmdName = cmdArgs.get(0);

                if (isBuiltin(cmdName)) {
                    boolean isLast = (i == pipelineCommands.size() - 1);
                    Redirects r = extractRedirects(cmdArgs);

                    File currentPipeFile = null;
                    if (!isLast && r.out == null) {
                        currentPipeFile = File.createTempFile("codecrafters_pipe", ".tmp");
                        currentPipeFile.deleteOnExit();
                    }

                    PrintStream out = System.out;
                    PrintStream err = System.err;
                    boolean customOut = false;
                    boolean customErr = false;

                    try {
                        if (r.out != null) {
                            Path p = Paths.get(r.out);
                            if (!p.isAbsolute()) p = Paths.get(currentDir, r.out);
                            out = new PrintStream(new FileOutputStream(p.normalize().toFile(), r.appendOut));
                            customOut = true;
                        } else if (currentPipeFile != null) {
                            out = new PrintStream(new FileOutputStream(currentPipeFile));
                            customOut = true;
                        }

                        if (r.err != null) {
                            Path p = Paths.get(r.err);
                            if (!p.isAbsolute()) p = Paths.get(currentDir, r.err);
                            err = new PrintStream(new FileOutputStream(p.normalize().toFile(), r.appendErr));
                            customErr = true;
                        }

                        executeBuiltin(cmdName, cmdArgs, out, err);
                    } catch (IOException e) {
                        System.err.println("bash: " + e.getMessage());
                    } finally {
                        if (customOut && out != System.out) out.close();
                        if (customErr && err != System.err) err.close();
                    }

                    prevInputFile = currentPipeFile;
                    i++;
                } else {
                    // Collect consecutive external commands into one pipeline segment
                    List<List<String>> extSegment = new ArrayList<>();
                    List<Redirects> extRedirects = new ArrayList<>();
                    while (i < pipelineCommands.size() && !pipelineCommands.get(i).isEmpty() && !isBuiltin(pipelineCommands.get(i).get(0))) {
                        List<String> extArgs = new ArrayList<>(pipelineCommands.get(i));
                        Redirects r = extractRedirects(extArgs);
                        extSegment.add(extArgs);
                        extRedirects.add(r);
                        i++;
                    }

                    if (!extSegment.isEmpty()) {
                        List<ProcessBuilder> pbs = new ArrayList<>();
                        boolean anyNotFound = false;

                        for (int si = 0; si < extSegment.size(); si++) {
                            List<String> extArgs = extSegment.get(si);
                            Redirects r = extRedirects.get(si);

                            String path = getPath(extArgs.get(0));
                            if (path == null) {
                                System.out.println(extArgs.get(0) + ": command not found");
                                anyNotFound = true;
                                break;
                            }

                            ProcessBuilder pb = new ProcessBuilder(extArgs);
                            pb.directory(new File(currentDir));

                            // First in segment: handle input
                            if (si == 0) {
                                if (prevInputFile != null) {
                                    pb.redirectInput(prevInputFile);
                                } else {
                                    pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
                                }
                            }
                            // For intermediate processes, leave input/output unset
                            // so startPipeline can wire them together via pipes

                            // Last in overall pipeline: direct stdout to terminal (or file)
                            boolean isLastOverall = (i == pipelineCommands.size()) && (si == extSegment.size() - 1);
                            // Last in this external segment but more commands follow (builtins): pipe to temp file
                            boolean isLastInSegment = (si == extSegment.size() - 1);

                            if (isLastInSegment) {
                                if (r.out != null) {
                                    Path p = Paths.get(r.out);
                                    if (!p.isAbsolute()) p = Paths.get(currentDir, r.out);
                                    pb.redirectOutput(r.appendOut ? ProcessBuilder.Redirect.appendTo(p.normalize().toFile()) : ProcessBuilder.Redirect.to(p.normalize().toFile()));
                                } else if (isLastOverall) {
                                    pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                                } else {
                                    // More commands follow (builtins) — pipe to temp file
                                    File tempOut = File.createTempFile("codecrafters_pipe", ".tmp");
                                    tempOut.deleteOnExit();
                                    pb.redirectOutput(ProcessBuilder.Redirect.to(tempOut));
                                    prevInputFile = tempOut;
                                }
                            }
                            // intermediate processes: no output redirect set (startPipeline handles it)

                            if (r.err != null) {
                                Path p = Paths.get(r.err);
                                if (!p.isAbsolute()) p = Paths.get(currentDir, r.err);
                                pb.redirectError(r.appendErr ? ProcessBuilder.Redirect.appendTo(p.normalize().toFile()) : ProcessBuilder.Redirect.to(p.normalize().toFile()));
                            } else {
                                pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                            }

                            pbs.add(pb);
                        }

                        if (!anyNotFound && !pbs.isEmpty()) {
                            try {
                                List<Process> procs = ProcessBuilder.startPipeline(pbs);
                                allExternalProcesses.addAll(procs);
                            } catch (IOException e) {
                                System.err.println(e.getMessage());
                            }
                        }
                        if (anyNotFound || i >= pipelineCommands.size()) {
                            prevInputFile = null;
                        }
                    }
                }
            }

            if (runInBackground) {
                if (!allExternalProcesses.isEmpty()) {
                    Process process = allExternalProcesses.get(allExternalProcesses.size() - 1);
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
                }
            } else {
                for (Process p : allExternalProcesses) {
                    p.waitFor();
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
            } else if (c == '|' && !inSingleQuotes && !inDoubleQuotes) {
                if (inArg) {
                    args.add(currentArg.toString());
                    currentArg.setLength(0);
                }
                args.add("|");
                inArg = false;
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
