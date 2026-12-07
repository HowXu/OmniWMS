package cn.howxu.omniwms.operation.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface ClaimMapper {
    record Task(long orderId, long reservationId, String status, String assignee) {
    }

    record Action(long taksId, String actionType, String actor, String status) {
    }

    @Select("""
            SELECT order_id, reservation_id, status, assignee
            FROM pick_task WHERE id = #{id} FOR UPDATE
            """)
    Task lockTask(@Param("id") long id);

    @Select("""
            SELECT task_id, action_type, actor, status
            FROM task_action WHERE operation_id = #{op}
            """)
    Action findAction(@Param("op") String op);

    @Insert("""
            INSERT INTO task_action (operation_id, task_id, action_type, actor)
            VALUES (#{op}, #{id}, 'CLAIM', #{actor})
            """)
    void insertClaim(@Param("op") String op, @Param("id") long id, @Param("actor") String actor);

    @Update("UPDATE pick_task SET assignee = #{actor} WHERE id = #{id}")
    void assign(@Param("id") long id, @Param("actor") String actor);

    @Update("""
            UPDATE pick_task t JOIN task_action a ON a.task_id = t.id
            SET t.status = #{taskStatus}, a.status = #{actionStatus}
            WHERE t.id = #{id} AND a.operation_id = #{op} AND a.action_type = 'CLAIM'
              AND t.status = 'READY' AND a.status = 'PENDING'
            """)
    void finishClaim(@Param("id") long id, @Param("op") String op,
            @Param("taskStatus") String taskStatus,
            @Param("actionStatus") String actionStatus);
}
