import java.util.*;

/**
 * Base abstraction for all file system nodes.
 * Extensible: permissions, timestamps, owner, etc. can be added here.
 */
abstract class Node {
    private final String name;
    private DirectoryNode parent;

    protected Node(String name, DirectoryNode parent) {
        this.name = Objects.requireNonNull(name);
        this.parent = parent;
    }

    public String getName() {
        return name;
    }

    public DirectoryNode getParent() {
        return parent;
    }

    public void setParent(DirectoryNode parent) {
        this.parent = parent;
    }

    public abstract boolean isFile();

    public boolean isDirectory() {
        return !isFile();
    }
}

/**
 * Leaf node: represents a file containing text content.
 */
final class FileNode extends Node {

    private String content;

    public FileNode(String name, DirectoryNode parent) {
        super(name, parent);
        this.content = "";
    }

    @Override
    public boolean isFile() {
        return true;
    }

    public String read() {
        return content;
    }

    public void write(String content) {
        this.content = (content == null) ? "" : content;
    }

    public int size() {
        return content.length();
    }
}

/**
 * Composite node: directory containing children (files or subdirectories).
 */
final class DirectoryNode extends Node {

    private final Map<String, Node> children = new HashMap<>();

    public DirectoryNode(String name, DirectoryNode parent) {
        super(name, parent);
    }

    @Override
    public boolean isFile() {
        return false;
    }

    public void addChild(Node node) {
        String name = node.getName();
        if (children.containsKey(name)) {
            throw new IllegalArgumentException("Name already exists in directory: " + name);
        }
        children.put(name, node);
        node.setParent(this);
    }

    public Node getChild(String name) {
        Node node = children.get(name);
        if (node == null) {
            throw new NoSuchElementException("No such entry: " + name);
        }
        return node;
    }

    public void removeChild(String name) {
        if (!children.containsKey(name)) {
            throw new NoSuchElementException("No such entry: " + name);
        }
        children.remove(name);
    }

    public List<String> listChildren() {
        List<String> names = new ArrayList<>(children.keySet());
        Collections.sort(names);
        return names;
    }
}

/**
 * Facade for the in-memory file system.
 * Supports mkdir, touch, ls, rm, cat on absolute paths.
 */
final class FileSystem {

    private final DirectoryNode root;

    public FileSystem() {
        // root has no parent
        this.root = new DirectoryNode("/", null);
    }

    // ---------------- Public API ---------------- //

    public void mkdir(String path) {
        DirectoryNode parentDir = getParentDirectory(path);
        String name = getLeafName(path);
        DirectoryNode newDir = new DirectoryNode(name, parentDir);
        parentDir.addChild(newDir);
    }

    public void touch(String path) {
        touch(path, "");
    }

    public void touch(String path, String content) {
        DirectoryNode parentDir = getParentDirectory(path);
        String name = getLeafName(path);

        try {
            Node existing = parentDir.getChild(name);
            if (!existing.isFile()) {
                throw new IllegalArgumentException("Cannot touch: '" + path + "' is a directory");
            }
            FileNode file = (FileNode) existing;
            file.write(content); // overwrite semantics
        } catch (NoSuchElementException e) {
            FileNode file = new FileNode(name, parentDir);
            file.write(content);
            parentDir.addChild(file);
        }
    }

    public List<String> ls(String path) {
        Node node = traverse(path);
        if (node.isFile()) {
            // For file, return its own name as per common convention.
            return Collections.singletonList(node.getName());
        } else {
            DirectoryNode dir = (DirectoryNode) node;
            return dir.listChildren();
        }
    }

    public void rm(String path) {
        if ("/".equals(path)) {
            throw new IllegalArgumentException("Cannot remove root directory");
        }
        DirectoryNode parentDir = getParentDirectory(path);
        String name = getLeafName(path);
        // Recursive delete is implicit: removing the reference makes subtree eligible for GC.
        parentDir.removeChild(name);
    }

    public String cat(String path) {
        Node node = traverse(path);
        if (!node.isFile()) {
            throw new IllegalArgumentException("Cannot cat directory: " + path);
        }
        FileNode file = (FileNode) node;
        return file.read();
    }

    // ---------------- Internal helpers ---------------- //

    private Node traverse(String path) {
        if ("/".equals(path)) {
            return root;
        }
        List<String> components = splitComponents(path);
        Node current = root;

        for (String name : components) {
            if (!current.isDirectory()) {
                throw new IllegalStateException("Expected directory while traversing: " + name);
            }
            DirectoryNode dir = (DirectoryNode) current;
            current = dir.getChild(name);
        }
        return current;
    }

    private DirectoryNode getParentDirectory(String path) {
        if (path == null || !path.startsWith("/") || "/".equals(path)) {
            throw new IllegalArgumentException("Invalid path: " + path);
        }

        List<String> components = splitComponents(path);
        if (components.isEmpty()) {
            throw new IllegalArgumentException("Invalid path: " + path);
        }

        // parent components: all but last
        List<String> parentComponents = components.subList(0, components.size() - 1);
        Node current = root;

        for (String part : parentComponents) {
            if (!current.isDirectory()) {
                throw new IllegalStateException("Expected directory in path: " + part);
            }
            DirectoryNode dir = (DirectoryNode) current;
            current = dir.getChild(part);
        }

        if (!current.isDirectory()) {
            throw new IllegalStateException("Parent is not a directory for path: " + path);
        }

        return (DirectoryNode) current;
    }

    private String getLeafName(String path) {
        List<String> components = splitComponents(path);
        if (components.isEmpty()) {
            throw new IllegalArgumentException("Invalid path: " + path);
        }
        return components.get(components.size() - 1);
    }

    private List<String> splitComponents(String path) {
        String trimmed = path.trim();
        if (!trimmed.startsWith("/")) {
            throw new IllegalArgumentException("Only absolute paths are supported: " + path);
        }
        if ("/".equals(trimmed)) {
            return Collections.emptyList();
        }
        String withoutRoot = trimmed.substring(1); // drop leading '/'
        String[] parts = withoutRoot.split("/");
        List<String> result = new ArrayList<>();
        for (String part : parts) {
            if (!part.isEmpty()) {
                result.add(part);
            }
        }
        return result;
    }
}

/**
 * Demonstration of usage.
 */
public class InMemoryFileSystemDemo {

    public static void main(String[] args) {
        FileSystem fs = new FileSystem();

        // 1. Creating directories
        fs.mkdir("/docs");
        fs.mkdir("/docs/projects");
        fs.mkdir("/images");

        // 2. Creating files
        fs.touch("/docs/notes.txt", "These are some notes.");
        fs.touch("/docs/projects/todo.txt", "1. Design FS\n2. Write code");

        // 3. Listing contents
        System.out.println("ls(\"/\") = " + fs.ls("/"));                     // [docs, images]
        System.out.println("ls(\"/docs\") = " + fs.ls("/docs"));             // [notes.txt, projects]
        System.out.println("ls(\"/docs/projects\") = " + fs.ls("/docs/projects")); // [todo.txt]

        // 4. Reading files
        System.out.println("cat(\"/docs/notes.txt\") = " + fs.cat("/docs/notes.txt"));

        // 5. Recursive delete: remove directory subtree
        fs.rm("/docs/projects");
        System.out.println("ls(\"/docs\") after rm(\"/docs/projects\") = " + fs.ls("/docs"));

        // Delete a single file
        fs.rm("/docs/notes.txt");
        System.out.println("ls(\"/docs\") after rm(\"/docs/notes.txt\") = " + fs.ls("/docs"));
    }
}
