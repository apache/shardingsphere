/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.apache.shardingsphere.encrypt.rule.column.item;

import lombok.AccessLevel;
import lombok.Getter;
import org.apache.shardingsphere.encrypt.algorithm.engine.EncryptAlgorithmEngine;
import org.apache.shardingsphere.encrypt.spi.EncryptAlgorithm;
import org.apache.shardingsphere.infra.algorithm.core.context.AlgorithmSQLContext;
import org.apache.shardingsphere.infra.parameter.NationalCharacterString;

import java.util.LinkedList;
import java.util.List;

/**
 * Cipher column item.
 */
@Getter
public final class CipherColumnItem {
    
    private final String name;
    
    private final EncryptAlgorithm encryptor;
    
    @Getter(AccessLevel.NONE)
    private final String encoder;
    
    public CipherColumnItem(final String name, final EncryptAlgorithm encryptor) {
        this.name = name;
        this.encryptor = encryptor;
        encoder = EncryptAlgorithmEngine.findEncoder(encryptor).orElse(null);
    }
    
    /**
     * Encrypt.
     *
     * @param databaseName database name
     * @param schemaName schema name
     * @param tableName table name
     * @param logicColumnName logic column name
     * @param originalValue original value
     * @return encrypted value
     */
    public Object encrypt(final String databaseName, final String schemaName, final String tableName, final String logicColumnName, final Object originalValue) {
        Object logicalValue = NationalCharacterString.unwrap(originalValue);
        if (null == logicalValue) {
            return null;
        }
        return EncryptAlgorithmEngine.encrypt(encryptor, logicalValue, new AlgorithmSQLContext(databaseName, schemaName, tableName, logicColumnName), encoder, false);
    }
    
    /**
     * Encrypt.
     *
     * @param databaseName database name
     * @param schemaName schema name
     * @param tableName table name
     * @param logicColumnName logic column name
     * @param originalValues original values
     * @return encrypted values
     */
    public List<Object> encrypt(final String databaseName, final String schemaName, final String tableName, final String logicColumnName, final List<Object> originalValues) {
        AlgorithmSQLContext algorithmSQLContext = new AlgorithmSQLContext(databaseName, schemaName, tableName, logicColumnName);
        List<Object> result = new LinkedList<>();
        for (Object each : originalValues) {
            Object logicalValue = NationalCharacterString.unwrap(each);
            result.add(null == logicalValue ? null : EncryptAlgorithmEngine.encrypt(encryptor, logicalValue, algorithmSQLContext, encoder, false));
        }
        return result;
    }
    
    /**
     * Decrypt.
     *
     * @param databaseName database name
     * @param schemaName schema name
     * @param tableName table name
     * @param logicColumnName logic column name
     * @param cipherValue cipher value
     * @return decrypted value
     */
    public Object decrypt(final String databaseName, final String schemaName, final String tableName, final String logicColumnName, final Object cipherValue) {
        if (null == cipherValue) {
            return null;
        }
        return EncryptAlgorithmEngine.decrypt(encryptor, cipherValue, new AlgorithmSQLContext(databaseName, schemaName, tableName, logicColumnName), encoder);
    }
}
