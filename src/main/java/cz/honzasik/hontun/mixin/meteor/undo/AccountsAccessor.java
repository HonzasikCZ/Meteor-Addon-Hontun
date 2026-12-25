package cz.honzasik.hontun.mixin.meteor.undo;

import meteordevelopment.meteorclient.systems.accounts.Account;
import meteordevelopment.meteorclient.systems.accounts.Accounts;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

@Mixin(value = Accounts.class, remap = false)
public interface AccountsAccessor {
    @Accessor("accounts")
    List<Account<?>> hontun$accounts();
}
