# 潮汐观测卡货币接入 API

TRS 1.2.0 通过 `com.trs.api.currency.CurrencyProvider` 接入其他模组的货币。提供者在服务端读取余额并完成扣款，不需要把虚拟货币转换成实体物品。

## 直接注册

```java
import com.trs.api.currency.CurrencyProvider;
import com.trs.api.currency.TidalCurrencyApi;

TidalCurrencyApi.registerProvider(new MyCurrencyProvider());
```

也可以通过 NeoForge IMC 注册，避免在编译期直接调用注册方法：

```java
InterModComms.sendTo(
        "trs",
        TidalCurrencyApi.IMC_REGISTER_PROVIDER,
        MyCurrencyProvider::new
);
```

Provider ID 必须唯一。所有余额修改方法都会由 TRS 在服务端线程调用。

## Provider 最小实现

```java
public final class MyCurrencyProvider implements CurrencyProvider {
    private static final ResourceLocation PROVIDER =
            ResourceLocation.fromNamespaceAndPath("example", "account");
    private static final ResourceLocation COIN =
            ResourceLocation.fromNamespaceAndPath("example", "coin");

    @Override public ResourceLocation id() { return PROVIDER; }
    @Override public String displayTranslationKey(ResourceLocation currencyId) {
        return "currency.example.coin";
    }
    @Override public int balance(ServerPlayer player, ResourceLocation currencyId) {
        return ExampleAccounts.balance(player.getUUID());
    }
    @Override public boolean consume(ServerPlayer player, ResourceLocation currencyId, int amount) {
        return ExampleAccounts.tryConsume(player.getUUID(), amount);
    }
}
```

`balance` 和 `consume` 都由 TRS 在服务端线程调用。`consume` 必须先确认余额充足，只在能够完整扣除请求数量时返回 `true`。

## 服务端配置引用

```json5
"currencies": {
  "example_coin": {
    "type": "external",
    "provider": "example:account",
    "currency": "example:coin"
  },
  "ftb_money": {
    "type": "external",
    "provider": "trs:ftb_library",
    "currency": "ftblibrary:active_currency"
  }
}
```

随后在等级配置中引用别名：

```json5
"levels": {
  "1": {
    "observe_currency": "example_coin",
    "observe_cost": 2,
    "redeem_currency": "example_coin"
  }
}
```

实体物品货币仍可直接使用物品 ID，或通过 `type: "item"` 定义别名。

FTB Library 适配读取当前激活的 FTB CurrencyProvider。VSS 与 FTB 账户由原模组保存，TRS 在观测和兑换时直接读取并扣除原账户余额。
