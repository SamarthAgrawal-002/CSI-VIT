import java.util.*;

/**
 * Domain entity representing a university course.
 */
final class Course {
    private final String id;
    private String name;
    // Direct prerequisites: store course IDs for loose coupling.
    private final Set<String> prerequisites = new HashSet<>();

    public Course(String id, String name) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.name = Objects.requireNonNull(name, "name must not be null");
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void rename(String newName) {
        this.name = Objects.requireNonNull(newName, "name must not be null");
    }

    public Set<String> getPrerequisites() {
        // Return unmodifiable to preserve encapsulation.
        return Collections.unmodifiableSet(prerequisites);
    }

    boolean addPrerequisite(String prerequisiteId, int maxPrereqs) {
        if (prerequisites.size() >= maxPrereqs && !prerequisites.contains(prerequisiteId)) {
            throw new IllegalStateException(
                "Course " + id + " cannot have more than " + maxPrereqs + " prerequisites");
        }
        return prerequisites.add(prerequisiteId);
    }

    void removePrerequisite(String prerequisiteId) {
        prerequisites.remove(prerequisiteId);
    }

    void clearPrerequisite(String prerequisiteId) {
        prerequisites.remove(prerequisiteId);
    }
}

/**
 * Repository / catalog for courses.
 * Isolated for testability and SRP.
 */
final class CourseCatalog {
    private final Map<String, Course> courses = new HashMap<>();
    private final int maxCourses;

    public CourseCatalog(int maxCourses) {
        this.maxCourses = maxCourses;
    }

    public Course getCourse(String id) {
        Course course = courses.get(id);
        if (course == null) {
            throw new NoSuchElementException("No such course: " + id);
        }
        return course;
    }

    public boolean exists(String id) {
        return courses.containsKey(id);
    }

    public void addCourse(Course course) {
        if (courses.size() >= maxCourses && !courses.containsKey(course.getId())) {
            throw new IllegalStateException("Cannot add more than " + maxCourses + " courses");
        }
        if (courses.containsKey(course.getId())) {
            throw new IllegalArgumentException("Course already exists: " + course.getId());
        }
        courses.put(course.getId(), course);
    }

    public void removeCourse(String id) {
        if (!courses.containsKey(id)) {
            throw new NoSuchElementException("No such course: " + id);
        }
        courses.remove(id);
    }

    public Collection<Course> getAllCourses() {
        return Collections.unmodifiableCollection(courses.values());
    }
}

/**
 * Main service / facade handling business rules and graph logic.
 */
final class CourseManager {

    private static final int DEFAULT_MAX_COURSES = 1000;
    private static final int DEFAULT_MAX_PREREQS = 10;

    private final CourseCatalog catalog;
    private final int maxPrerequisitesPerCourse;

    public CourseManager() {
        this(DEFAULT_MAX_COURSES, DEFAULT_MAX_PREREQS);
    }

    public CourseManager(int maxCourses, int maxPrerequisitesPerCourse) {
        this.catalog = new CourseCatalog(maxCourses);
        this.maxPrerequisitesPerCourse = maxPrerequisitesPerCourse;
    }

    // ------------- Public API ------------- //

    public void addCourse(String courseId, String name) {
        Course course = new Course(courseId, name);
        catalog.addCourse(course);
    }

    public void addPrerequisite(String courseId, String prerequisiteId) {
        if (courseId.equals(prerequisiteId)) {
            throw new IllegalArgumentException("A course cannot be its own prerequisite: " + courseId);
        }
        Course course = catalog.getCourse(courseId);
        Course prerequisite = catalog.getCourse(prerequisiteId); // ensures it exists

        // Check that adding prerequisiteId to courseId will not create a cycle.
        // i.e., ensure courseId is NOT reachable from prerequisiteId.
        if (createsCycle(courseId, prerequisiteId)) {
            throw new IllegalStateException(
                "Adding prerequisite " + prerequisiteId + " to " + courseId + " would create a cycle");
        }

        // All checks passed, add the prerequisite.
        course.addPrerequisite(prerequisite.getId(), maxPrerequisitesPerCourse);
    }

    public void removeCourse(String courseId) {
        // Remove the course from all other courses' prerequisite sets.
        for (Course course : catalog.getAllCourses()) {
            course.removePrerequisite(courseId);
        }
        // Remove the course itself.
        catalog.removeCourse(courseId);
    }

    public List<String> listPrerequisites(String courseId) {
        Course course = catalog.getCourse(courseId);
        Set<String> visited = new HashSet<>();
        Deque<String> stack = new ArrayDeque<>();

        // Start with direct prerequisites
        for (String prereqId : course.getPrerequisites()) {
            stack.push(prereqId);
        }

        while (!stack.isEmpty()) {
            String currentId = stack.pop();
            if (visited.contains(currentId)) {
                continue;
            }
            visited.add(currentId);
            Course currentCourse = catalog.getCourse(currentId);
            for (String prereqId : currentCourse.getPrerequisites()) {
                if (!visited.contains(prereqId)) {
                    stack.push(prereqId);
                }
            }
        }

        // Return deterministic ordering, e.g., sorted by ID
        List<String> result = new ArrayList<>(visited);
        Collections.sort(result);
        return result;
    }

    public boolean canEnroll(String courseId, Collection<String> completedCourses) {
        Set<String> completedSet = new HashSet<>(completedCourses);
        List<String> requiredPrereqs = listPrerequisites(courseId);

        for (String prereqId : requiredPrereqs) {
            if (!completedSet.contains(prereqId)) {
                return false;
            }
        }
        return true;
    }

    // ------------- Internal helpers ------------- //

    /**
     * Check if adding an edge prerequisiteId -> courseId (course depends on prerequisite)
     * would create a cycle.
     *
     * That is, check if courseId is reachable from prerequisiteId in the current graph.
     * If yes, adding this edge closes a cycle. [p] -> ... -> [courseId]
     */
    private boolean createsCycle(String courseId, String prerequisiteId) {
        // DFS/BFS starting from prerequisiteId; if we can reach courseId, it would form a cycle.
        Set<String> visited = new HashSet<>();
        Deque<String> stack = new ArrayDeque<>();
        stack.push(prerequisiteId);

        while (!stack.isEmpty()) {
            String currentId = stack.pop();
            if (currentId.equals(courseId)) {
                return true; // cycle detected
            }
            if (visited.contains(currentId)) {
                continue;
            }
            visited.add(currentId);
            Course current = catalog.getCourse(currentId);
            for (String prereqOfCurrent : current.getPrerequisites()) {
                if (!visited.contains(prereqOfCurrent)) {
                    stack.push(prereqOfCurrent);
                }
            }
        }
        return false;
    }
}

/**
 * Sample driver demonstrating usage.
 */
public class CourseManagementDemo {

    public static void main(String[] args) {
        CourseManager manager = new CourseManager();

        // Course creation
        manager.addCourse("CS101", "Intro to CS");
        manager.addCourse("CS201", "Data Structures");
        manager.addCourse("CS301", "Algorithms");
        manager.addCourse("MATH101", "Discrete Math");

        // Adding prerequisites
        manager.addPrerequisite("CS201", "CS101");   // CS101 -> CS201
        manager.addPrerequisite("CS301", "CS201");   // CS201 -> CS301
        manager.addPrerequisite("CS301", "MATH101"); // MATH101 -> CS301

        // Listing prerequisites
        System.out.println("Prereqs of CS301: " + manager.listPrerequisites("CS301"));
        // Example possible output (sorted): [CS201, CS101, MATH101]

        // Enrollment checks
        List<String> completed1 = Arrays.asList("CS101", "CS201", "MATH101");
        System.out.println("Can enroll CS301 with " + completed1 + " -> "
            + manager.canEnroll("CS301", completed1)); // true

        List<String> completed2 = Arrays.asList("CS101");
        System.out.println("Can enroll CS301 with " + completed2 + " -> "
            + manager.canEnroll("CS301", completed2)); // false

        // Course removal
        manager.removeCourse("MATH101");
        System.out.println("Prereqs of CS301 after removing MATH101: "
            + manager.listPrerequisites("CS301"));

        // Attempting to create a cycle (should throw)
        try {
            // currently: CS101 -> CS201, CS201 -> CS301
            // Adding CS101 as prerequisite of CS301 is fine (just another edge)
            manager.addPrerequisite("CS301", "CS101");

            // But adding CS301 as prerequisite of CS101 would create cycle:
            // CS101 -> CS201 -> CS301 -> CS101
            manager.addPrerequisite("CS101", "CS301");
        } catch (Exception ex) {
            System.out.println("Cycle detection worked: " + ex.getMessage());
        }
    }
}
