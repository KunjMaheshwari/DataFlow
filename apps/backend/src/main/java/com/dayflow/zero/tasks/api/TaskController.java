package com.dayflow.zero.tasks.api;

import com.dayflow.zero.common.pagination.Pagination;
import com.dayflow.zero.tasks.application.TaskService;
import com.dayflow.zero.tasks.domain.RecurrenceFrequency;
import com.dayflow.zero.tasks.domain.Task;
import com.dayflow.zero.tasks.domain.Task.TaskCategory;
import com.dayflow.zero.tasks.domain.Task.TaskDetails;
import com.dayflow.zero.tasks.domain.Task.TaskOverview;
import com.dayflow.zero.tasks.domain.Task.TaskTag;
import com.dayflow.zero.tasks.domain.TaskPriority;
import com.dayflow.zero.tasks.domain.TaskStatus;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class TaskController {

    public record DependencyRequest(String dependsOnTaskId) {}

    public record CategoryRequest(String name, String description) {}

    public record TagRequest(String name) {}

    public record RecurrenceRequest(String frequency, int intervalValue, String timezone, Boolean active) {}

    private final TaskService taskService;

    public TaskController(TaskService taskService) {
        this.taskService = taskService;
    }

    @PostMapping("/tasks")
    public ResponseEntity<TaskDetails> createTask(@RequestBody JsonNode body) {
        TaskDetails created = taskService.createTask(parseCreateCommand(body, null, null));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/tasks")
    public Pagination.PageResponse<Task> listTasks(
            @RequestParam(defaultValue = "all") String view,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String priority,
            @RequestParam(required = false) String categoryId,
            @RequestParam(required = false) String tagId,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "UTC") String timezone,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String direction) {
        TaskStatus st = (status != null && !status.isBlank()) ? TaskStatus.parse(status) : null;
        TaskPriority pr = (priority != null && !priority.isBlank()) ? TaskPriority.parse(priority) : null;
        return taskService.listTasks(
                view, st, pr, categoryId, tagId, q, timezone,
                Pagination.PageRequest.of(page, size, sortBy, direction));
    }

    @GetMapping("/tasks/overview")
    public TaskOverview getOverview(@RequestParam(defaultValue = "UTC") String timezone) {
        return taskService.getOverview(timezone);
    }

    @GetMapping("/tasks/{id}")
    public TaskDetails getTask(@PathVariable String id) {
        return taskService.getTaskDetails(id);
    }

    @PatchMapping("/tasks/{id}")
    public TaskDetails updateTask(@PathVariable String id, @RequestBody JsonNode body) {
        return taskService.updateTask(id, parseUpdateCommand(body));
    }

    @PostMapping("/tasks/{id}/complete")
    public TaskService.CompleteTaskResult completeTask(@PathVariable String id) {
        return taskService.completeTask(id);
    }

    @PostMapping("/tasks/{id}/reopen")
    public TaskDetails reopenTask(@PathVariable String id) {
        return taskService.reopenTask(id);
    }

    @PostMapping("/tasks/{id}/archive")
    public TaskDetails archiveTask(@PathVariable String id) {
        return taskService.archiveTask(id);
    }

    @PostMapping("/tasks/{id}/restore")
    public TaskDetails restoreTask(@PathVariable String id) {
        return taskService.restoreTask(id);
    }

    @DeleteMapping("/tasks/{id}")
    public ResponseEntity<Void> deleteTask(@PathVariable String id) {
        taskService.deleteTask(id);
        return ResponseEntity.noContent().build();
    }

    /* Subtasks */
    @PostMapping("/tasks/{id}/subtasks")
    public ResponseEntity<TaskDetails> createSubtask(@PathVariable String id, @RequestBody JsonNode body) {
        TaskDetails created = taskService.createTask(parseCreateCommand(body, id, null));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/tasks/{id}/subtasks")
    public List<Task> listSubtasks(@PathVariable String id) {
        return taskService.getTaskDetails(id).subtasks();
    }

    @PatchMapping("/tasks/{id}/subtasks/{subtaskId}")
    public TaskDetails updateSubtask(
            @PathVariable String id,
            @PathVariable String subtaskId,
            @RequestBody JsonNode body) {
        return taskService.updateTask(subtaskId, parseUpdateCommand(body));
    }

    @DeleteMapping("/tasks/{id}/subtasks/{subtaskId}")
    public ResponseEntity<Void> deleteSubtask(@PathVariable String id, @PathVariable String subtaskId) {
        taskService.deleteTask(subtaskId);
        return ResponseEntity.noContent().build();
    }

    /* Dependencies */
    @PostMapping("/tasks/{id}/dependencies")
    public TaskDetails addDependency(@PathVariable String id, @RequestBody DependencyRequest req) {
        return taskService.addDependency(id, req.dependsOnTaskId());
    }

    @DeleteMapping("/tasks/{id}/dependencies/{dependencyId}")
    public TaskDetails removeDependency(@PathVariable String id, @PathVariable String dependencyId) {
        return taskService.removeDependency(id, dependencyId);
    }

    /* Recurrence */
    @PostMapping("/tasks/{id}/recurrence")
    public TaskDetails setRecurrence(@PathVariable String id, @RequestBody RecurrenceRequest req) {
        return taskService.setRecurrence(id, new TaskService.RecurrenceInput(
                RecurrenceFrequency.parse(req.frequency()),
                req.intervalValue() > 0 ? req.intervalValue() : 1,
                req.timezone(),
                req.active()));
    }

    @DeleteMapping("/tasks/{id}/recurrence")
    public TaskDetails deleteRecurrence(@PathVariable String id) {
        return taskService.deleteRecurrence(id);
    }

    /* Categories & Tags */
    @GetMapping("/task-categories")
    public List<TaskCategory> listCategories() {
        return taskService.listCategories();
    }

    @PostMapping("/task-categories")
    public ResponseEntity<TaskCategory> createCategory(@RequestBody CategoryRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(taskService.createCategory(req.name(), req.description()));
    }

    @PatchMapping("/task-categories/{id}")
    public TaskCategory updateCategory(@PathVariable String id, @RequestBody CategoryRequest req) {
        return taskService.updateCategory(id, req.name(), req.description());
    }

    @DeleteMapping("/task-categories/{id}")
    public ResponseEntity<Void> deleteCategory(@PathVariable String id) {
        taskService.deleteCategory(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/task-tags")
    public List<TaskTag> listTags() {
        return taskService.listTags();
    }

    @PostMapping("/task-tags")
    public ResponseEntity<TaskTag> createTag(@RequestBody TagRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(taskService.createTag(req.name()));
    }

    @PatchMapping("/task-tags/{id}")
    public TaskTag renameTag(@PathVariable String id, @RequestBody TagRequest req) {
        return taskService.renameTag(id, req.name());
    }

    @DeleteMapping("/task-tags/{id}")
    public ResponseEntity<Void> deleteTag(@PathVariable String id) {
        taskService.deleteTag(id);
        return ResponseEntity.noContent().build();
    }

    /* Explicit Smart Inbox -> Task conversion */
    @PostMapping("/inbox/{inboxItemId}/convert/task")
    public ResponseEntity<TaskDetails> convertInboxToTask(
            @PathVariable String inboxItemId,
            @RequestBody JsonNode body) {
        TaskDetails created = taskService.convertInboxItemToTask(
                inboxItemId, parseCreateCommand(body, null, inboxItemId));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    private static TaskService.CreateTaskCommand parseCreateCommand(
            JsonNode b, String parentId, String sourceInboxId) {
        TaskService.RecurrenceInput rec = null;
        if (b.has("recurrence") && b.get("recurrence").isObject()) {
            JsonNode rn = b.get("recurrence");
            rec = new TaskService.RecurrenceInput(
                    RecurrenceFrequency.parse(textOrNull(rn, "frequency")),
                    rn.has("intervalValue") ? rn.get("intervalValue").asInt(1) : 1,
                    textOrNull(rn, "timezone"),
                    rn.has("active") ? rn.get("active").asBoolean(true) : Boolean.TRUE
            );
        }
        return new TaskService.CreateTaskCommand(
                textOrNull(b, "title"),
                textOrNull(b, "description"),
                b.has("priority") && !b.get("priority").isNull() ? TaskPriority.parse(b.get("priority").asText()) : TaskPriority.MEDIUM,
                instantOrNull(b, "dueAt"),
                instantOrNull(b, "startAt"),
                intOrNull(b, "estimatedDurationMinutes"),
                textOrNull(b, "categoryId"),
                parentId != null ? parentId : textOrNull(b, "parentTaskId"),
                sourceInboxId != null ? sourceInboxId : textOrNull(b, "sourceInboxItemId"),
                stringListOrNull(b, "tagIds"),
                rec
        );
    }

    private static TaskService.UpdateTaskCommand parseUpdateCommand(JsonNode b) {
        return new TaskService.UpdateTaskCommand(
                textOrNull(b, "title"),
                textOrNull(b, "description"),
                b.has("status") && !b.get("status").isNull() ? TaskStatus.parse(b.get("status").asText()) : null,
                b.has("priority") && !b.get("priority").isNull() ? TaskPriority.parse(b.get("priority").asText()) : null,
                b.has("dueAt"),
                instantOrNull(b, "dueAt"),
                b.has("startAt"),
                instantOrNull(b, "startAt"),
                intOrNull(b, "estimatedDurationMinutes"),
                intOrNull(b, "actualDurationMinutes"),
                b.has("categoryId"),
                textOrNull(b, "categoryId"),
                intOrNull(b, "position"),
                stringListOrNull(b, "tagIds")
        );
    }

    private static String textOrNull(JsonNode b, String f) {
        return b.has(f) && !b.get(f).isNull() ? b.get(f).asText() : null;
    }

    private static Integer intOrNull(JsonNode b, String f) {
        return b.has(f) && b.get(f).isIntegralNumber() ? b.get(f).asInt() : null;
    }

    private static Instant instantOrNull(JsonNode b, String f) {
        String s = textOrNull(b, f);
        return (s != null && !s.isBlank()) ? Instant.parse(s) : null;
    }

    private static List<String> stringListOrNull(JsonNode b, String f) {
        if (!b.has(f) || !b.get(f).isArray()) return null;
        List<String> out = new ArrayList<>();
        for (JsonNode n : b.get(f)) out.add(n.asText());
        return out;
    }
}
