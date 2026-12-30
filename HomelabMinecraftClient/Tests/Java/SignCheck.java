import com.nowcent.homelab.minecraftclient.performance.SignLayout;
import net.minecraft.ChatFormatting;
import net.minecraft.client.StringSplitter;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

public final class SignCheck {
    private static void require(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    public static void main(String[] args) {
        var split = new StringSplitter((code, style) -> 1f);
        require(split.splitLines(Component.empty(), 90, Style.EMPTY).isEmpty());
        require(!split.splitLines(Component.literal(" "), 90, Style.EMPTY).isEmpty());
        var empty = FormattedCharSequence.EMPTY;
        var lines = new FormattedCharSequence[]{empty, empty, empty, empty};
        require(SignLayout.blank(lines, false, false));
        require(SignLayout.blank(lines, true, true));
        require(!SignLayout.blank(lines, false, true));
        require(!SignLayout.blank(lines, true, false));
        require(!SignLayout.blank(null, false, false));
        for (int i=0; i<4; i++) {
            lines[i] = sink -> true;
            require(!SignLayout.blank(lines, false, false));
            lines[i] = FormattedCharSequence.forward(" ", Style.EMPTY);
            require(!SignLayout.blank(lines, true, true));
            lines[i] = empty;
        }
        require(SignLayout.literal(Component.literal("测试 ABC")));
        require(!SignLayout.literal(Component.literal("A").append("B")));
        require(!SignLayout.literal(Component.translatable("menu.test")));
        require(!SignLayout.literal(Component.literal("A").withStyle(ChatFormatting.OBFUSCATED)));
        require(!SignLayout.literal(Component.literal("\u00a7kA")));
        var cache = new SignLayout();
        var a = FormattedCharSequence.forward("abc", Style.EMPTY);
        var b = FormattedCharSequence.forward("abc", Style.EMPTY);
        cache.remember(a, 17);
        require(cache.width(a) == 17 && cache.width(b) == null);
        SignLayout.invalidate();
        require(cache.width(a) == null);
        cache.remember(b, 22);
        require(cache.width(a) == null && cache.width(b) == 22);
        for (int i=0; i<256; i++) cache.remember(FormattedCharSequence.codepoint(i, Style.EMPTY), i);
        require(cache.width(b) == null);
        System.out.println("PASS sign filtering, empty faces/lines, style exclusions, font reload and identity cache");
    }
}
