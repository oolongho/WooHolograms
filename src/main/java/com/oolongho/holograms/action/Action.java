package com.oolongho.holograms.action;
import com.oolongho.holograms.api.action.ClickType;

import com.oolongho.holograms.visibility.Conditions;
import java.util.List;
import java.util.Map;
import org.bukkit.entity.Player;

/**
 * 动作类
 * 参考 DecentHolograms 的 Action 实现
 * 表示一个可执行的动作
 * 
 */
public class Action {

    /**
     * 动作类型
     */
    private final ActionType type;
    private List<Map<?, ?>> conditions = List.of();

    public static Action read(Object raw) {
        if (raw instanceof String text) return new Action(text);
        if (raw instanceof Map<?, ?> map && map.get("action") instanceof String text) {
            Action result = new Action(text);
            result.conditions = Conditions.read(map.get("conditions"));
            return result;
        }
        throw new IllegalArgumentException("Expected action string or action map");
    }

    public Object serialize() {
        return conditions.isEmpty() ? toString() : Map.of("action", toString(), "conditions", conditions);
    }

    public Action edited(ActionType nextType, String nextData) {
        Action result = new Action(nextType, nextData, clickType);
        result.conditions = conditions;
        return result;
    }

    public List<Map<?, ?>> conditions() { return conditions; }

    public Action withConditions(List<Map<?, ?>> rules) {
        Action copy = edited(type, data);
        copy.conditions = Conditions.read(rules);
        return copy;
    }

    public boolean resolved() { return ActionType.getByName(type.getName()) != null; }

    private static ActionType resolve(String name) {
        ActionType known = ActionType.getByName(name);
        if (known != null) return known;
        if (!name.matches("[a-zA-Z0-9_.-]+")) throw new IllegalArgumentException("Invalid action name: " + name);
        return new ActionType(name) {
            @Override public boolean execute(Player player, String... args) { return false; }
        };
    }

    /**
     * 动作数据
     */
    private String data;

    /**
     * 点击类型（可选）
     */
    private ClickType clickType;

    /**
     * 从字符串创建动作
     * 格式: TYPE:DATA 或 TYPE
     * 
     * @param string 动作字符串
     * @throws IllegalArgumentException 如果动作类型无效
     */
    public Action(String string) {
        if (string == null || string.isEmpty()) {
            throw new IllegalArgumentException("动作字符串不能为空");
        }

        String normalized = normalizeActionString(string);

        if (normalized.contains(":")) {
            String[] spl = normalized.split(":", 2);
            this.type = resolve(spl[0]);
            this.data = spl.length > 1 ? spl[1] : "";
        } else {
            this.type = resolve(normalized);
            this.data = null;
        }

        this.clickType = ClickType.ANY;
    }

    private static String normalizeActionString(String s) {
        if (s.startsWith("[") && s.contains("]")) {
            int end = s.indexOf(']');
            if (end <= 1) return s;
            String typeName = s.substring(1, end);
            String rest = s.substring(end + 1).trim();
            s = rest.isEmpty() ? typeName : typeName + ":" + rest;
        }
        // 只在类型前缀部分替换 CONNECT，避免误替换 data 部分中的 CONNECT
        if (s.contains(":")) {
            String[] parts = s.split(":", 2);
            if (parts[0].equalsIgnoreCase("CONNECT")) {
                parts[0] = "SERVER";
            }
            s = parts[0] + ":" + parts[1];
        } else if (s.equalsIgnoreCase("CONNECT")) {
            s = "SERVER";
        }
        return s;
    }

    /**
     * 创建动作
     * 
     * @param type 动作类型
     * @param data 动作数据
     */
    public Action(ActionType type, String data) {
        this.type = type;
        this.data = data;
        this.clickType = ClickType.ANY;
    }

    /**
     * 创建动作（带点击类型）
     * 
     * @param type 动作类型
     * @param data 动作数据
     * @param clickType 点击类型
     */
    public Action(ActionType type, String data, ClickType clickType) {
        this.type = type;
        this.data = data;
        this.clickType = clickType != null ? clickType : ClickType.ANY;
    }

    /**
     * 执行动作
     *
     * @param player 玩家
     * @return 是否成功
     */
    public boolean execute(Player player) {
        if (player == null) return false;
        if (!Conditions.matches(conditions, player)) return true;
        ActionType current = ActionType.getByName(type.getName());
        if (current == null) return false;
        return data == null ? current.executeWithDebug(player) : current.executeWithDebug(player, data);
    }

    /**
     * 获取动作类型
     * 
     * @return 动作类型
     */
    public ActionType getType() {
        ActionType current = ActionType.getByName(type.getName());
        return current == null ? type : current;
    }

    /**
     * 获取动作数据
     * 
     * @return 动作数据
     */
    public String getData() {
        return data;
    }

    /**
     * 设置动作数据
     * 
     * @param data 动作数据
     */
    public void setData(String data) {
        this.data = data;
    }

    /**
     * 获取点击类型
     * 
     * @return 点击类型
     */
    public ClickType getClickType() {
        return clickType;
    }

    /**
     * 设置点击类型
     * 
     * @param clickType 点击类型
     */
    public void setClickType(ClickType clickType) {
        this.clickType = clickType;
    }

    @Override
    public String toString() {
        if (data == null || data.isEmpty()) {
            return type.getName();
        }
        return type.getName() + ":" + data;
    }

    /**
     * 从字符串解析动作
     * 
     * @param string 动作字符串
     * @return 动作实例，如果解析失败返回 null
     */
    public static Action fromString(String string) {
        try {
            return new Action(string);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
